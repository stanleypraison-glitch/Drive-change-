package app.familyaccounts

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import app.familyaccounts.data.AppState
import app.familyaccounts.data.Category
import app.familyaccounts.data.Family
import app.familyaccounts.data.Loan
import app.familyaccounts.data.LoanDirection
import app.familyaccounts.data.LoanEntry
import app.familyaccounts.data.LoanEntryKind
import app.familyaccounts.data.Member
import app.familyaccounts.data.Session
import app.familyaccounts.data.Transaction
import app.familyaccounts.data.TxType
import app.familyaccounts.data.Wallet
import app.familyaccounts.data.WalletType
import app.familyaccounts.ui.MainScaffold
import app.familyaccounts.ui.auth.AuthScreen
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.theme.FamilyAccountsTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * Runs the real screens on the JVM with sample data, checks the main flows,
 * and saves screenshots to docs/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class AppScreensTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var container: AppContainer
    private val familyId = "f0000000-0000-0000-0000-000000000001"
    private val me = "a0000000-0000-0000-0000-000000000001"
    private val spouse = "a0000000-0000-0000-0000-000000000002"
    private val session = Session("token", "refresh", Long.MAX_VALUE / 2, me, "anand@example.com", "Anand")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        context.getSharedPreferences("family", 0).edit().putString("familyId", familyId).putString("userId", me).commit()
        container = AppContainer(context, "https://example.invalid", "test-key", inMemoryDatabase = true)
        container.store.save(session)
        runBlocking { seed() }
    }

    private suspend fun seed() {
        val sync = container.db.syncDao()
        val now = "2026-12-01T10:00:00Z"
        sync.upsertFamilies(listOf(Family(familyId, "Our Family", "K7MP4XQ2")))
        sync.upsertMembers(listOf(Member(familyId, me, "Anand"), Member(familyId, spouse, "Priya")))
        val cash = Wallet("w1", familyId, "Cash", WalletType.CASH, 500000, createdAt = "2026-01-01T00:00:00Z")
        val bank = Wallet("w2", familyId, "SBI Savings", WalletType.BANK, 8500000, createdAt = "2026-01-01T00:00:01Z")
        val upi = Wallet("w3", familyId, "GPay", WalletType.UPI, 0, createdAt = "2026-01-01T00:00:02Z")
        sync.upsertWallets(listOf(cash, bank, upi))
        fun cat(id: String, name: String, icon: String, kind: String = TxType.EXPENSE, budget: Long = 0) =
            Category(id, familyId, name, kind, icon, budget, createdAt = now)
        sync.upsertCategories(
            listOf(
                cat("c1", "Groceries", "🛒", budget = 1200000),
                cat("c2", "Milk", "🥛", budget = 180000),
                cat("c3", "Electricity", "💡", budget = 250000),
                cat("c4", "School Fees", "🎓"),
                cat("c5", "Tithes & Offerings", "🙏"),
                cat("c6", "Fuel & Transport", "⛽", budget = 300000),
                cat("i1", "Salary", "💼", TxType.INCOME),
            ),
        )
        val today = LocalDate.now()
        val month = today.withDayOfMonth(1)
        fun tx(id: String, type: String, amount: Long, wallet: String, cat: String?, day: Int, note: String, by: String, to: String? = null) =
            Transaction(
                id, familyId, type, amount, wallet, to, cat,
                month.plusDays((day - 1).toLong().coerceAtMost(today.dayOfMonth - 1L)).toString(),
                note, by, "2026-12-0${day.coerceAtMost(9)}T0$day:00:00Z",
            )
        sync.upsertTransactions(
            listOf(
                tx("t1", TxType.INCOME, 6500000, "w2", "i1", 1, "December salary", me),
                tx("t2", TxType.EXPENSE, 450000, "w2", "c5", 1, "", me),
                tx("t3", TxType.EXPENSE, 284050, "w3", "c1", 2, "Monthly provisions", spouse),
                tx("t4", TxType.EXPENSE, 16800, "w1", "c2", 3, "", spouse),
                tx("t5", TxType.EXPENSE, 210000, "w3", "c3", 4, "EB bill", me),
                tx("t6", TxType.TRANSFER, 1000000, "w2", null, 4, "ATM", me, to = "w1"),
                tx("t7", TxType.EXPENSE, 120000, "w1", "c6", 5, "Petrol", me),
                tx("t8", TxType.EXPENSE, 96500, "w1", "c1", 5, "Vegetables & rice", spouse),
            ),
        )
        sync.upsertLoans(
            listOf(
                Loan("l1", familyId, "Ravi (cousin)", LoanDirection.GIVEN, createdAt = now),
                Loan("l2", familyId, "Uncle", LoanDirection.TAKEN, "For the bike", createdAt = "2026-11-01T00:00:00Z"),
            ),
        )
        sync.upsertLoanEntries(
            listOf(
                LoanEntry("e1", familyId, "l1", LoanEntryKind.PRINCIPAL, 2000000, "w2", "2026-10-10", createdBy = me, createdAt = now),
                LoanEntry("e2", familyId, "l1", LoanEntryKind.REPAYMENT, 500000, "w2", "2026-11-10", createdBy = me, createdAt = now),
                LoanEntry("e3", familyId, "l2", LoanEntryKind.PRINCIPAL, 4000000, null, "2026-09-01", createdBy = me, createdAt = now),
            ),
        )
    }

    private fun setMain() {
        compose.setContent {
            FamilyAccountsTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        MainScaffold(AppState.Ready(session, familyId))
                    }
                }
            }
        }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)

    private fun shot(name: String) {
        compose.waitForIdle()
        val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun mainScreensShowFamilyData() {
        setMain()
        waitFor("SBI Savings")
        // Opening balances + this month's entries: 5,000 + 85,000 + 65,000 − 4,500 − 2,840.50 − 168 − 2,100 − 1,200 − 965 + loans (−20,000 + 5,000)
        waitFor("₹1,28,226.50")
        shot("1-home")

        compose.onNodeWithText("History").performClick()
        waitFor("Monthly provisions")
        shot("2-history")

        compose.onNodeWithText("Budgets").performClick()
        waitFor("With a budget")
        shot("3-budgets")

        compose.onNodeWithText("Loans").performClick()
        waitFor("Ravi (cousin)")
        shot("4-loans")

        compose.onNodeWithText("More").performClick()
        waitFor("K7MP 4XQ2")
        shot("5-more")
    }

    @Test
    fun addingAnExpenseUpdatesTheMonth() {
        setMain()
        waitFor("SBI Savings")
        compose.onNodeWithText("− Expense").performClick()
        waitFor("Paid from")
        compose.onNodeWithText("Amount").performTextInput("250")
        compose.onNodeWithText("🥛 Milk").performClick()
        compose.onNodeWithText("Note (optional)").performTextInput("Evening milk")
        shot("6-add-expense")
        compose.onNodeWithText("Save").performClick()
        waitFor("Evening milk")

        val saved = runBlocking { container.db.syncDao().dirtyTransactions() }
        assertEquals(1, saved.size)
        assertEquals(25000L, saved.first().amountMinor)
        assertEquals("c2", saved.first().categoryId)
        assertEquals(me, saved.first().createdBy)
    }

    @Test
    fun signInScreen() {
        compose.setContent {
            FamilyAccountsTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    Surface(color = MaterialTheme.colorScheme.background) { AuthScreen() }
                }
            }
        }
        waitFor("Create account")
        shot("0-sign-in")
    }
}
