package app.familyaccounts.data

import android.content.Context
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.familyaccounts.FamilyApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

data class SyncStatus(
    val running: Boolean = false,
    /** System.currentTimeMillis() of the last sync that finished without errors. */
    val lastSuccessAt: Long? = null,
    val error: String? = null,
)

/**
 * Keeps the phone's database and Supabase in step.
 *
 * 1. Push: every row changed on this phone (dirty != 0) is upserted to the server.
 * 2. Pull: rows the server changed since the last pull are copied down, except
 *    rows that were changed again on this phone meanwhile (those are pushed next time).
 *
 * The last write wins when both phones edit the same entry.
 */
class SyncManager(
    private val context: Context,
    private val db: AppDatabase,
    private val client: SupabaseClient,
    private val session: SessionManager,
    private val json: Json,
    scope: CoroutineScope,
) {
    private val dao = db.syncDao()
    private val mutex = Mutex()
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status
    val pendingChanges: Flow<Int> = dao.pendingCount()

    init {
        scope.launch {
            for (request in requests) syncNow()
        }
    }

    /** Ask for a sync soon; repeated requests while one is waiting are merged. */
    fun requestSync() {
        requests.trySend(Unit)
    }

    /** Called after every local change: sync now, and again from the background once online. */
    fun onLocalChange() {
        requestSync()
        val work = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(5, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("push-changes", ExistingWorkPolicy.REPLACE, work)
    }

    fun cancelBackgroundWork() {
        WorkManager.getInstance(context).cancelUniqueWork("push-changes")
    }

    /** Returns false only when it should be retried later (for example no internet). */
    suspend fun syncNow(): Boolean = mutex.withLock {
        val ready = session.ready ?: return true
        _status.update { it.copy(running = true) }
        try {
            push()
            pull(ready.familyId)
            _status.value = SyncStatus(lastSuccessAt = System.currentTimeMillis())
            true
        } catch (e: SignedOutException) {
            _status.value = SyncStatus()
            true
        } catch (e: ApiException) {
            _status.update { it.copy(running = false, error = e.message) }
            false
        } catch (e: Exception) {
            _status.update { it.copy(running = false, error = "Sync problem: ${e.message ?: e.javaClass.simpleName}") }
            false
        }
    }

    // ---------------------------------------------------------------- Push

    private suspend fun push() {
        // Parents first, so the other phone never sees an entry before its wallet or category.
        pushTable("wallets", Wallet.serializer(), dao::dirtyWallets, dao::cleanWallet)
        pushTable("categories", Category.serializer(), dao::dirtyCategories, dao::cleanCategory)
        pushTable("funds", Fund.serializer(), dao::dirtyFunds, dao::cleanFund)
        pushTable("loans", Loan.serializer(), dao::dirtyLoans, dao::cleanLoan)
        pushTable("transactions", Transaction.serializer(), dao::dirtyTransactions, dao::cleanTransaction)
        pushTable("loan_entries", LoanEntry.serializer(), dao::dirtyLoanEntries, dao::cleanLoanEntry)
    }

    private suspend fun <T : Syncable> pushTable(
        table: String,
        serializer: KSerializer<T>,
        dirtyRows: suspend () -> List<T>,
        markClean: suspend (String, Long) -> Unit,
    ) {
        val rows = dirtyRows()
        for (chunk in rows.chunked(200)) {
            client.upsert(table, json.encodeToString(ListSerializer(serializer), chunk))
            // Only rows that were not edited again during the upload become clean.
            db.withTransaction { chunk.forEach { markClean(it.id, it.dirty) } }
        }
    }

    // ---------------------------------------------------------------- Pull

    private suspend fun pull(familyId: String) {
        val families = client.select("families", listOf("select" to "id,name,invite_code", "id" to "eq.$familyId"))
        dao.upsertFamilies(json.decodeFromString(ListSerializer(Family.serializer()), families))

        val members = client.select(
            "family_members",
            listOf("select" to "family_id,user_id,display_name", "family_id" to "eq.$familyId"),
        )
        val memberRows = json.decodeFromString(ListSerializer(Member.serializer()), members)
        db.withTransaction {
            dao.clearMembers(familyId)
            dao.upsertMembers(memberRows)
        }

        pullTable("wallets", Wallet.serializer(), familyId, Wallet::updatedAt, dao::walletDirty, dao::upsertWallets)
        pullTable("categories", Category.serializer(), familyId, Category::updatedAt, dao::categoryDirty, dao::upsertCategories)
        pullTable("funds", Fund.serializer(), familyId, Fund::updatedAt, dao::fundDirty, dao::upsertFunds)
        pullTable("loans", Loan.serializer(), familyId, Loan::updatedAt, dao::loanDirty, dao::upsertLoans)
        pullTable("transactions", Transaction.serializer(), familyId, Transaction::updatedAt, dao::transactionDirty, dao::upsertTransactions)
        pullTable("loan_entries", LoanEntry.serializer(), familyId, LoanEntry::updatedAt, dao::loanEntryDirty, dao::upsertLoanEntries)
    }

    private suspend fun <T : Syncable> pullTable(
        table: String,
        serializer: KSerializer<T>,
        familyId: String,
        updatedAt: (T) -> String?,
        localDirty: suspend (String) -> Long?,
        save: suspend (List<T>) -> Unit,
    ) {
        val cursor = dao.cursor(table)
        // Look back a little in case a slow write on the other phone landed with an older timestamp.
        val since = cursor?.let { iso(it).minusSeconds(OVERLAP_SECONDS).toString() }
        var newest: Instant? = cursor?.let { iso(it) }
        var after: Pair<String, String>? = null // (updated_at, id) of the last row of the previous page

        while (true) {
            val params = mutableListOf(
                "select" to "*",
                "family_id" to "eq.$familyId",
                "order" to "updated_at.asc,id.asc",
                "limit" to PAGE_SIZE.toString(),
            )
            val last = after
            if (last != null) {
                params += "or" to "(updated_at.gt.${last.first},and(updated_at.eq.${last.first},id.gt.${last.second}))"
            } else if (since != null) {
                params += "updated_at" to "gte.$since"
            }
            val rows = json.decodeFromString(ListSerializer(serializer), client.select(table, params))
            db.withTransaction {
                save(rows.filter { (localDirty(it.id) ?: 0L) == 0L })
            }
            for (row in rows) {
                val ts = updatedAt(row)?.let(::iso) ?: continue
                if (newest == null || ts.isAfter(newest)) newest = ts
            }
            if (rows.size < PAGE_SIZE) break
            val lastRow = rows.last()
            after = (updatedAt(lastRow)?.let { iso(it).toString() } ?: break) to lastRow.id
        }
        newest?.let { dao.setCursor(SyncCursor(table, it.toString())) }
    }

    private fun iso(text: String): Instant =
        runCatching { OffsetDateTime.parse(text).toInstant() }.getOrElse { Instant.parse(text) }

    companion object {
        private const val PAGE_SIZE = 500
        private const val OVERLAP_SECONDS = 120L
    }
}

/** Runs a sync from the background once the phone is online, so changes made offline get uploaded. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FamilyApp
        return if (app.container.sync.syncNow()) Result.success() else Result.retry()
    }
}
