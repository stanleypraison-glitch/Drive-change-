package app.familyaccounts.data

import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Every change the user makes goes through here. Changes are written to the
 * phone first (so the app works offline), marked dirty, and then synced.
 */
class Repository(
    private val db: AppDatabase,
    private val session: SessionManager,
    private val sync: SyncManager,
) {
    val dao: AppDao = db.appDao()

    private val lastStamp = AtomicLong(0)

    /** Strictly increasing, so two quick edits never share a dirty marker. */
    private fun stamp(): Long = lastStamp.updateAndGet { maxOf(it + 1, System.currentTimeMillis()) }

    private fun now(): String = Instant.now().toString()
    private fun newId(): String = UUID.randomUUID().toString()

    private fun ids(): Pair<String, String> {
        val ready = session.ready ?: error("Not signed in")
        return ready.familyId to ready.session.userId
    }

    private suspend fun changed(block: suspend () -> Unit) {
        db.withTransaction { block() }
        sync.onLocalChange()
    }

    // ---------------------------------------------------------------- Transactions

    suspend fun saveTransaction(
        existingId: String?,
        type: String,
        amountMinor: Long,
        walletId: String,
        toWalletId: String?,
        categoryId: String?,
        date: LocalDate,
        note: String,
        fundId: String? = null,
    ) = changed {
        val (familyId, userId) = ids()
        val existing = existingId?.let { dao.transaction(it) }
        // Church money is only ever spent for or received from the fund, never a transfer.
        val fund = fundId?.takeIf { type != TxType.TRANSFER }
        val row = Transaction(
            id = existing?.id ?: newId(),
            familyId = existing?.familyId ?: familyId,
            type = type,
            amountMinor = amountMinor,
            walletId = walletId,
            toWalletId = if (type == TxType.TRANSFER) toWalletId else null,
            categoryId = if (type == TxType.TRANSFER || fund != null) null else categoryId,
            occurredOn = date.toString(),
            note = note.trim(),
            createdBy = existing?.createdBy ?: userId,
            createdAt = existing?.createdAt ?: now(),
            updatedAt = existing?.updatedAt,
            deleted = false,
            fundId = fund,
            dirty = stamp(),
        )
        dao.upsertTransaction(row)
    }

    suspend fun deleteTransaction(id: String) = changed {
        dao.transaction(id)?.let { dao.upsertTransaction(it.copy(deleted = true, dirty = stamp())) }
    }

    // ---------------------------------------------------------------- Wallets

    suspend fun saveWallet(existing: Wallet?, name: String, type: String, openingBalanceMinor: Long, archived: Boolean) =
        changed {
            val (familyId, userId) = ids()
            dao.upsertWallet(
                existing?.copy(
                    name = name.trim(), type = type, openingBalanceMinor = openingBalanceMinor,
                    archived = archived, dirty = stamp(),
                ) ?: Wallet(
                    id = newId(), familyId = familyId, name = name.trim(), type = type,
                    openingBalanceMinor = openingBalanceMinor, archived = archived,
                    createdBy = userId, createdAt = now(), dirty = stamp(),
                )
            )
        }

    /** Deletes the wallet when nothing uses it; otherwise returns false (archive it instead). */
    suspend fun deleteWallet(wallet: Wallet): Boolean {
        if (dao.walletUsage(wallet.id) > 0) return false
        changed { dao.upsertWallet(wallet.copy(deleted = true, dirty = stamp())) }
        return true
    }

    // ---------------------------------------------------------------- Funds (church money)

    suspend fun saveFund(existing: Fund?, name: String, archived: Boolean) = changed {
        val (familyId, userId) = ids()
        dao.upsertFund(
            existing?.copy(name = name.trim(), archived = archived, dirty = stamp())
                ?: Fund(
                    id = newId(), familyId = familyId, name = name.trim(), archived = archived,
                    createdBy = userId, createdAt = now(), dirty = stamp(),
                )
        )
    }

    /** Deletes the fund when it has no entries; otherwise returns false (hide it instead). */
    suspend fun deleteFund(fund: Fund): Boolean {
        if (dao.fundUsage(fund.id) > 0) return false
        changed { dao.upsertFund(fund.copy(deleted = true, dirty = stamp())) }
        return true
    }

    // ---------------------------------------------------------------- Categories

    suspend fun saveCategory(existing: Category?, name: String, kind: String, icon: String, budgetMinor: Long, archived: Boolean) =
        changed {
            val (familyId, userId) = ids()
            dao.upsertCategory(
                existing?.copy(
                    name = name.trim(), kind = kind, icon = icon.trim(), budgetMinor = budgetMinor,
                    archived = archived, dirty = stamp(),
                ) ?: Category(
                    id = newId(), familyId = familyId, name = name.trim(), kind = kind, icon = icon.trim(),
                    budgetMinor = budgetMinor, archived = archived, createdBy = userId, createdAt = now(),
                    dirty = stamp(),
                )
            )
        }

    suspend fun setBudget(category: Category, budgetMinor: Long) = changed {
        val current = dao.category(category.id) ?: category
        dao.upsertCategory(current.copy(budgetMinor = budgetMinor, dirty = stamp()))
    }

    /** Deletes the category when no entry uses it; otherwise returns false (archive it instead). */
    suspend fun deleteCategory(category: Category): Boolean {
        if (dao.categoryUsage(category.id) > 0) return false
        changed { dao.upsertCategory(category.copy(deleted = true, dirty = stamp())) }
        return true
    }

    // ---------------------------------------------------------------- Loans

    suspend fun createLoan(
        person: String,
        direction: String,
        amountMinor: Long,
        walletId: String?,
        date: LocalDate,
        note: String,
    ): String {
        val loanId = newId()
        changed {
            val (familyId, userId) = ids()
            dao.upsertLoan(
                Loan(
                    id = loanId, familyId = familyId, person = person.trim(), direction = direction,
                    note = note.trim(), createdBy = userId, createdAt = now(), dirty = stamp(),
                )
            )
            dao.upsertLoanEntry(
                LoanEntry(
                    id = newId(), familyId = familyId, loanId = loanId, kind = LoanEntryKind.PRINCIPAL,
                    amountMinor = amountMinor, walletId = walletId, occurredOn = date.toString(),
                    note = "", createdBy = userId, createdAt = now(), dirty = stamp(),
                )
            )
        }
        return loanId
    }

    suspend fun updateLoan(loan: Loan, person: String = loan.person, note: String = loan.note, closed: Boolean = loan.closed) =
        changed {
            val current = dao.loan(loan.id) ?: loan
            dao.upsertLoan(current.copy(person = person.trim(), note = note.trim(), closed = closed, dirty = stamp()))
        }

    suspend fun addLoanEntry(loan: Loan, kind: String, amountMinor: Long, walletId: String?, date: LocalDate, note: String) =
        changed {
            val (_, userId) = ids()
            dao.upsertLoanEntry(
                LoanEntry(
                    id = newId(), familyId = loan.familyId, loanId = loan.id, kind = kind, amountMinor = amountMinor,
                    walletId = walletId, occurredOn = date.toString(), note = note.trim(), createdBy = userId,
                    createdAt = now(), dirty = stamp(),
                )
            )
        }

    suspend fun deleteLoanEntry(id: String) = changed {
        dao.loanEntry(id)?.let { dao.upsertLoanEntry(it.copy(deleted = true, dirty = stamp())) }
    }

    suspend fun deleteLoan(loan: Loan) = changed {
        dao.upsertLoanEntries(dao.loanEntriesOf(loan.id).map { it.copy(deleted = true, dirty = stamp()) })
        dao.upsertLoan(loan.copy(deleted = true, dirty = stamp()))
    }
}
