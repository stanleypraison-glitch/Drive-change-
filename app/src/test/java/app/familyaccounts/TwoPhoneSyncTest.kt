package app.familyaccounts

import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import app.familyaccounts.data.AppState
import app.familyaccounts.data.ApiException
import app.familyaccounts.data.LoanDirection
import app.familyaccounts.data.LoanEntryKind
import app.familyaccounts.data.MonthTotals
import app.familyaccounts.data.TxType
import app.familyaccounts.util.Dates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/**
 * Two "phones" (two app containers with their own databases) talk to a real
 * Supabase project and must end up seeing the same data.
 *
 * Runs only when E2E_SUPABASE_URL and E2E_SUPABASE_KEY are set, and only when the
 * project has "Confirm email" turned off (so no emails go to the test addresses).
 * Test accounts use e2e-...@example.com addresses so they are easy to remove.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TwoPhoneSyncTest {
    private val url = System.getenv("E2E_SUPABASE_URL").orEmpty()
    private val key = System.getenv("E2E_SUPABASE_KEY").orEmpty()

    private fun phone(name: String): AppContainer {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return AppContainer(context, url, key, inMemoryDatabase = true, storageName = name)
    }

    private suspend fun AppContainer.awaitReady(): AppState.Ready =
        withTimeout(15_000) { session.state.first { it is AppState.Ready } as AppState.Ready }

    private suspend fun AppContainer.syncOk() {
        val ok = sync.syncNow()
        assertTrue("sync failed: ${sync.status.value.error}", ok && sync.status.value.error == null)
    }

    private fun confirmEmailIsOff(): Boolean {
        val req = Request.Builder().url("$url/auth/v1/settings").header("apikey", key).build()
        OkHttpClient().newCall(req).execute().use { res ->
            return JSONObject(res.body!!.string()).optBoolean("mailer_autoconfirm", false)
        }
    }

    @Test
    fun twoPhonesStayInSync() = runBlocking {
        assumeTrue("E2E_SUPABASE_URL / E2E_SUPABASE_KEY not set", url.isNotBlank() && key.isNotBlank())
        assumeTrue("Turn off 'Confirm email' in Supabase to run this test", confirmEmailIsOff())
        WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
        val run = UUID.randomUUID().toString().take(8)
        val password = "Test-${UUID.randomUUID()}"

        // Phone A: new account, new family. The server seeds wallets and categories.
        val a = phone("A")
        assertTrue(a.session.signUp("Test A", "e2e-a-$run@example.com", password))
        withTimeout(15_000) { a.session.state.first { it is AppState.NeedsFamily } }
        a.session.createFamily("E2E Family $run", "Test A")
        val readyA = a.awaitReady()
        val fid = readyA.familyId
        a.syncOk()
        val walletsA = a.repo.dao.wallets(fid).first()
        assertEquals(3, walletsA.size)
        assertEquals(23, a.repo.dao.categories(fid).first().size)
        val code = a.repo.dao.family(fid).first()!!.inviteCode
        val milk = a.repo.dao.categories(fid).first().first { it.name == "Milk" }

        // A records an expense while "offline" (saved locally), then syncs.
        a.repo.saveTransaction(null, TxType.EXPENSE, 12_550, walletsA[0].id, null, milk.id, LocalDate.now(), "Milk", )
        a.syncOk()
        assertEquals(0, a.sync.pendingChanges.first())

        // Phone B: second account joins with the invite code (with a space and lower case, as people type it).
        val b = phone("B")
        assertTrue(b.session.signUp("Test B", "e2e-b-$run@example.com", password))
        withTimeout(15_000) { b.session.state.first { it is AppState.NeedsFamily } }
        b.session.joinFamily(code.take(4).lowercase() + " " + code.drop(4), "Test B")
        assertEquals(fid, b.awaitReady().familyId)
        b.syncOk()
        val seenByB = b.repo.dao.allTransactionRows(fid)
        assertEquals(1, seenByB.size)
        assertEquals("Milk", seenByB[0].tx.note)
        assertEquals("Test A", seenByB[0].createdByName)
        assertEquals(2, b.repo.dao.members(fid).first().size)

        // B edits A's entry and adds income; A sees both.
        val tx = seenByB[0].tx
        b.repo.saveTransaction(tx.id, tx.type, 13_000, tx.walletId, null, tx.categoryId, LocalDate.parse(tx.occurredOn), "Milk + curd")
        val salary = b.repo.dao.categories(fid).first().first { it.name == "Salary" }
        b.repo.saveTransaction(null, TxType.INCOME, 5_000_000, walletsA[1].id, null, salary.id, LocalDate.now(), "Salary")
        b.syncOk()
        a.syncOk()
        val rowsA = a.repo.dao.allTransactionRows(fid)
        assertEquals(2, rowsA.size)
        assertEquals(13_000L, rowsA.first { it.tx.id == tx.id }.tx.amountMinor)
        assertEquals("Test B", rowsA.first { it.tx.note == "Salary" }.createdByName)

        // A deletes the expense; it disappears on B.
        a.repo.deleteTransaction(tx.id)
        a.syncOk()
        b.syncOk()
        assertEquals(listOf("Salary"), b.repo.dao.allTransactionRows(fid).map { it.tx.note })

        // Loans and budgets travel too.
        val loanId = a.repo.createLoan("Ravi", LoanDirection.GIVEN, 2_000_000, walletsA[0].id, LocalDate.now(), "")
        a.repo.addLoanEntry(a.repo.dao.loan(loanId)!!, LoanEntryKind.REPAYMENT, 500_000, null, LocalDate.now(), "")
        a.repo.setBudget(milk, 150_000)
        a.syncOk()
        b.syncOk()
        val loanOnB = b.repo.dao.loansWithTotals(fid).first().single()
        assertEquals(1_500_000L, loanOnB.outstanding)
        assertEquals(150_000L, b.repo.dao.category(milk.id)!!.budgetMinor)

        // Church money: every new family gets a "Church" fund from the server. A pays for something
        // from their own pocket, B records the church paying it back and adds a second fund.
        val church = a.repo.dao.funds(fid).first().single()
        assertEquals("Church", church.name)
        a.repo.saveTransaction(null, TxType.EXPENSE, 250_000, walletsA[0].id, null, null, LocalDate.now(), "Flowers", church.id)
        a.syncOk()
        b.syncOk()
        assertEquals(250_000L, b.repo.dao.fundWithBalance(church.id).first()!!.balance)
        b.repo.saveTransaction(null, TxType.INCOME, 250_000, walletsA[0].id, null, null, LocalDate.now(), "Paid back", church.id)
        b.repo.saveFund(null, "Youth fellowship", archived = false)
        b.syncOk()
        a.syncOk()
        assertEquals(0L, a.repo.dao.fundWithBalance(church.id).first()!!.balance)
        assertEquals(setOf("Church", "Youth fellowship"), a.repo.dao.funds(fid).first().map { it.name }.toSet())
        assertEquals("Paid back", a.repo.dao.fundTransactionRows(church.id).first().first().tx.note)
        // The family's own month is untouched: only B's salary (A's milk expense was deleted).
        val (from, to) = Dates.range(YearMonth.now())
        assertEquals(MonthTotals(5_000_000, 0), a.repo.dao.monthTotals(fid, from, to).first())

        // More than one page of changes (the app pulls 500 at a time).
        repeat(520) { i ->
            b.repo.saveTransaction(null, TxType.EXPENSE, 100L + i, walletsA[2].id, null, milk.id, LocalDate.now(), "bulk $i")
        }
        b.syncOk()
        a.syncOk()
        assertEquals(523, a.repo.dao.allTransactionRows(fid).size)

        // An outsider can't join with a wrong code and sees nothing.
        val c = phone("C")
        assertTrue(c.session.signUp("Test C", "e2e-c-$run@example.com", password))
        withTimeout(15_000) { c.session.state.first { it is AppState.NeedsFamily } }
        try {
            c.session.joinFamily("WRONG123", "Test C")
            fail("joining with a wrong code should fail")
        } catch (e: ApiException) {
            assertTrue(e.message!!, e.message!!.contains("not found"))
        }
        val visible = c.client.select("transactions", listOf("select" to "id", "family_id" to "eq.$fid"))
        assertEquals("[]", visible.trim())
    }
}
