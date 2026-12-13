package app.familyaccounts.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.familyaccounts.data.MonthTotals
import app.familyaccounts.data.TxType
import app.familyaccounts.data.WalletType
import app.familyaccounts.ui.Nav
import app.familyaccounts.ui.church.ChurchCard
import app.familyaccounts.ui.church.heldForFunds
import app.familyaccounts.ui.components.BigAmount
import app.familyaccounts.ui.components.EmojiBadge
import app.familyaccounts.ui.components.EmptyState
import app.familyaccounts.ui.components.FUND_ICON
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.components.MonthSwitcher
import app.familyaccounts.ui.components.ScreenScaffold
import app.familyaccounts.ui.components.SectionCard
import app.familyaccounts.ui.components.SyncButton
import app.familyaccounts.ui.components.TransactionItem
import app.familyaccounts.ui.theme.LocalMoneyColors
import app.familyaccounts.util.Dates
import app.familyaccounts.util.Money
import java.time.YearMonth

@Composable
fun HomeScreen(familyId: String, month: YearMonth, onMonthChange: (YearMonth) -> Unit, nav: Nav) {
    val dao = LocalContainer.current.repo.dao
    val (from, to) = Dates.range(month)
    val family by remember(familyId) { dao.family(familyId) }.collectAsStateWithLifecycle(null)
    val totals by remember(familyId, month) { dao.monthTotals(familyId, from, to) }
        .collectAsStateWithLifecycle(MonthTotals(0, 0))
    val wallets by remember(familyId) { dao.walletsWithBalance(familyId) }.collectAsStateWithLifecycle(emptyList())
    val budgets by remember(familyId, month) { dao.expenseCategorySpend(familyId, from, to) }
        .collectAsStateWithLifecycle(emptyList())
    val rows by remember(familyId, month) { dao.transactionRows(familyId, from, to) }
        .collectAsStateWithLifecycle(emptyList())
    val funds by remember(familyId) { dao.fundsWithBalance(familyId) }.collectAsStateWithLifecycle(emptyList())
    val money = LocalMoneyColors.current

    ScreenScaffold(
        title = family?.name ?: "Family Accounts",
        isTab = true,
        actions = { SyncButton() },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.addTransaction(TxType.EXPENSE) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add") },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { MonthSwitcher(month, onMonthChange) }

            item {
                SectionCard {
                    Row {
                        BigAmount("Income", totals.income, money.income, Modifier.weight(1f))
                        BigAmount("Spent", totals.expense, money.expense, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    val left = totals.income - totals.expense
                    BigAmount(
                        if (left >= 0) "Saved this month" else "Overspent this month",
                        left,
                        if (left >= 0) money.income else money.expense,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { nav.addTransaction(TxType.EXPENSE) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = money.expense),
                        ) { Text("− Expense") }
                        Button(
                            onClick = { nav.addTransaction(TxType.INCOME) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = money.income),
                        ) { Text("+ Income") }
                    }
                    Spacer(Modifier.height(4.dp))
                    FilledTonalButton(onClick = { nav.addTransaction(TxType.TRANSFER) }, modifier = Modifier.fillMaxWidth()) {
                        Text("🔁  Move money between wallets")
                    }
                }
            }

            item {
                val active = wallets.filter { !it.wallet.archived }
                SectionCard(
                    title = "Wallets",
                    action = { TextButton(onClick = nav::wallets) { Text("Manage") } },
                ) {
                    Text("Total balance", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        Money.format(wallets.sumOf { it.balance }),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val held = heldForFunds(funds)
                    if (held > 0) {
                        Text(
                            "$FUND_ICON Includes ${Money.format(held)} of church money",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    active.forEach { w ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EmojiBadge(WalletType.icon(w.wallet.type))
                            Spacer(Modifier.width(12.dp))
                            Text(w.wallet.name, modifier = Modifier.weight(1f))
                            Text(
                                Money.format(w.balance),
                                fontWeight = FontWeight.Medium,
                                color = if (w.balance < 0) money.expense else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            if (funds.isNotEmpty()) {
                item { ChurchCard(funds, nav) }
            }

            val withBudget = budgets.filter { it.category.budgetMinor > 0 && !it.category.archived }
            if (withBudget.isNotEmpty()) {
                item {
                    SectionCard(
                        title = "Budgets",
                        action = { TextButton(onClick = { nav.tab("budgets") }) { Text("All") } },
                    ) {
                        withBudget
                            .sortedByDescending { it.spent.toDouble() / it.category.budgetMinor }
                            .take(4)
                            .forEach { b ->
                                val ratio = b.spent.toFloat() / b.category.budgetMinor
                                Column(Modifier.padding(vertical = 6.dp)) {
                                    Row {
                                        Text("${b.category.icon} ${b.category.name}", modifier = Modifier.weight(1f))
                                        Text(
                                            "${Money.format(b.spent)} / ${Money.format(b.category.budgetMinor)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (ratio > 1f) money.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    LinearProgressIndicator(
                                        progress = { ratio.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = if (ratio > 1f) money.expense else MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                    }
                }
            }

            item {
                SectionCard(
                    title = "Recent",
                    action = { TextButton(onClick = { nav.tab("history") }) { Text("See all") } },
                ) {
                    if (rows.isEmpty()) {
                        EmptyState("Nothing added in ${Dates.monthLabel(month)} yet.\nTap Add to record an expense or income.")
                    }
                    rows.take(6).forEachIndexed { i, row ->
                        if (i > 0) HorizontalDivider()
                        TransactionItem(row, horizontalPadding = 0.dp) { nav.editTransaction(row.tx.id) }
                    }
                }
            }
        }
    }
}
