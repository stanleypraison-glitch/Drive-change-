package app.familyaccounts.ui.budgets

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.familyaccounts.data.Category
import app.familyaccounts.data.CategorySpend
import app.familyaccounts.ui.Nav
import app.familyaccounts.ui.components.AmountField
import app.familyaccounts.ui.components.EmojiBadge
import app.familyaccounts.ui.components.ListHeader
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.components.MonthSwitcher
import app.familyaccounts.ui.components.ScreenScaffold
import app.familyaccounts.ui.components.SectionCard
import app.familyaccounts.ui.components.SyncButton
import app.familyaccounts.ui.theme.LocalMoneyColors
import app.familyaccounts.util.Dates
import app.familyaccounts.util.Money
import kotlinx.coroutines.launch
import java.time.YearMonth

@Composable
fun BudgetsScreen(familyId: String, month: YearMonth, onMonthChange: (YearMonth) -> Unit, nav: Nav) {
    val repo = LocalContainer.current.repo
    val (from, to) = Dates.range(month)
    val spend by remember(familyId, month) { repo.dao.expenseCategorySpend(familyId, from, to) }
        .collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<Category?>(null) }
    val scope = rememberCoroutineScope()
    val money = LocalMoneyColors.current

    val active = spend.filter { !it.category.archived || it.spent > 0 }
    val budgeted = active.filter { it.category.budgetMinor > 0 }
        .sortedByDescending { it.spent.toDouble() / it.category.budgetMinor }
    val notBudgeted = active.filter { it.category.budgetMinor == 0L }.sortedByDescending { it.spent }
    val totalBudget = budgeted.sumOf { it.category.budgetMinor }
    val totalSpentInBudgets = budgeted.sumOf { it.spent }

    ScreenScaffold(title = "Budgets", isTab = true, actions = { SyncButton() }) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { MonthSwitcher(month, onMonthChange, Modifier.padding(horizontal = 8.dp)) }
            item {
                SectionCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    if (totalBudget == 0L) {
                        Text("No budgets yet", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap a category below to set how much you plan to spend on it each month.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val left = totalBudget - totalSpentInBudgets
                        Text("Monthly budget", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${Money.format(totalSpentInBudgets)} of ${Money.format(totalBudget)}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(8.dp))
                        val ratio = totalSpentInBudgets.toFloat() / totalBudget
                        LinearProgressIndicator(
                            progress = { ratio.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = if (ratio > 1f) money.expense else MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (left >= 0) "${Money.format(left)} left" else "${Money.format(-left)} over budget",
                            color = if (left >= 0) money.income else money.expense,
                        )
                    }
                }
            }
            if (budgeted.isNotEmpty()) {
                item { ListHeader("With a budget") }
                items(budgeted, key = { it.category.id }) { BudgetRow(it) { editing = it.category } }
            }
            if (notBudgeted.isNotEmpty()) {
                item { ListHeader("No budget set", "Spent") }
                items(notBudgeted, key = { it.category.id }) { BudgetRow(it) { editing = it.category } }
            }
        }
    }

    editing?.let { cat ->
        BudgetDialog(
            category = cat,
            onSave = { amount ->
                editing = null
                scope.launch { repo.setBudget(cat, amount) }
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun BudgetRow(item: CategorySpend, onClick: () -> Unit) {
    val money = LocalMoneyColors.current
    val budget = item.category.budgetMinor
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiBadge(item.category.icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(item.category.name, modifier = Modifier.weight(1f))
                if (budget > 0) {
                    Text(
                        "${Money.format(item.spent)} / ${Money.format(budget)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.spent > budget) money.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(Money.format(item.spent), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (budget > 0) {
                val ratio = item.spent.toFloat() / budget
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { ratio.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = when {
                        ratio > 1f -> money.expense
                        ratio > 0.8f -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
                Spacer(Modifier.height(2.dp))
                val left = budget - item.spent
                Text(
                    if (left >= 0) "${Money.format(left)} left" else "${Money.format(-left)} over",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else money.expense,
                )
            }
        }
    }
}

@Composable
private fun BudgetDialog(category: Category, onSave: (Long) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable {
        mutableStateOf(if (category.budgetMinor > 0) Money.toInput(category.budgetMinor) else "")
    }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${category.icon} ${category.name}".trim()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("How much do you plan to spend on this each month? Leave empty for no budget.")
                AmountField(text, { text = it; error = false }, "Monthly budget", isError = error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (text.isBlank()) onSave(0) else {
                    val v = Money.parse(text)
                    if (v == null) error = true else onSave(v)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
