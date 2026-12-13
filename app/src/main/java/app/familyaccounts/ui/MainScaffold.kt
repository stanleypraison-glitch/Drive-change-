package app.familyaccounts.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.familyaccounts.data.AppState
import app.familyaccounts.ui.budgets.BudgetsScreen
import app.familyaccounts.ui.church.FundDetailScreen
import app.familyaccounts.ui.church.FundsScreen
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.home.HomeScreen
import app.familyaccounts.ui.loans.LoanDetailScreen
import app.familyaccounts.ui.loans.LoansScreen
import app.familyaccounts.ui.loans.NewLoanScreen
import app.familyaccounts.ui.more.CategoriesScreen
import app.familyaccounts.ui.more.MoreScreen
import app.familyaccounts.ui.more.WalletsScreen
import app.familyaccounts.ui.transactions.EditTransactionScreen
import app.familyaccounts.ui.transactions.TransactionsScreen
import kotlinx.coroutines.delay
import java.time.YearMonth

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Outlined.Home),
    Tab("history", "History", Icons.AutoMirrored.Outlined.ReceiptLong),
    Tab("budgets", "Budgets", Icons.Outlined.PieChart),
    Tab("loans", "Loans", Icons.Outlined.Handshake),
    Tab("more", "More", Icons.Outlined.MoreHoriz),
)

/**
 * Navigation helpers the screens call. Screens often navigate right after a
 * database write, so every call is moved onto the main thread first.
 */
class Nav(private val nav: NavHostController) {
    private val main = Handler(Looper.getMainLooper())

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    fun back() = onMain { nav.popBackStack() }
    fun addTransaction(type: String, fundId: String? = null) =
        onMain { nav.navigate("tx?type=$type" + (fundId?.let { "&fund=$it" } ?: "")) }
    fun editTransaction(id: String) = onMain { nav.navigate("tx?id=$id") }
    fun newLoan() = onMain { nav.navigate("loan/new") }
    fun loan(id: String) = onMain { nav.navigate("loan/$id") { popUpTo("loans") } }
    fun wallets() = onMain { nav.navigate("wallets") }
    fun categories() = onMain { nav.navigate("categories") }
    fun funds() = onMain { nav.navigate("funds") }
    fun fund(id: String) = onMain { nav.navigate("fund/$id") }
    fun tab(route: String) = onMain {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
}

@Composable
fun MainScaffold(ready: AppState.Ready) {
    val container = LocalContainer.current
    val navController = rememberNavController()
    val nav = Nav(navController)
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    // While the app is on screen, sync every 30 seconds so both phones stay current.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(ready.familyId) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                container.sync.requestSync()
                delay(30_000)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { nav.tab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(padding),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
        ) {
            val familyId = ready.familyId
            composable("home") { HomeScreen(familyId, month, { month = it }, nav) }
            composable("history") { TransactionsScreen(familyId, month, { month = it }, nav) }
            composable("budgets") { BudgetsScreen(familyId, month, { month = it }, nav) }
            composable("loans") { LoansScreen(familyId, nav) }
            composable("more") { MoreScreen(ready, nav) }
            composable(
                "tx?id={id}&type={type}&fund={fund}",
                arguments = listOf(
                    navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("type") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("fund") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { entry ->
                EditTransactionScreen(
                    familyId = familyId,
                    id = entry.arguments?.getString("id"),
                    initialType = entry.arguments?.getString("type"),
                    initialFundId = entry.arguments?.getString("fund"),
                    nav = nav,
                )
            }
            composable("loan/new") { NewLoanScreen(familyId, nav) }
            composable("loan/{id}") { entry -> LoanDetailScreen(familyId, entry.arguments?.getString("id") ?: "", nav) }
            composable("wallets") { WalletsScreen(familyId, nav) }
            composable("categories") { CategoriesScreen(familyId, nav) }
            composable("funds") { FundsScreen(familyId, nav) }
            composable("fund/{id}") { entry -> FundDetailScreen(familyId, entry.arguments?.getString("id") ?: "", nav) }
        }
    }
}
