package app.familyaccounts.ui.church

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.familyaccounts.data.Fund
import app.familyaccounts.data.FundWithBalance
import app.familyaccounts.data.TransactionRow
import app.familyaccounts.data.TxType
import app.familyaccounts.ui.Nav
import app.familyaccounts.ui.components.EmojiBadge
import app.familyaccounts.ui.components.EmptyState
import app.familyaccounts.ui.components.FUND_ICON
import app.familyaccounts.ui.components.ListBottomPadding
import app.familyaccounts.ui.components.ListHeader
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.components.MessageDialog
import app.familyaccounts.ui.components.ScreenScaffold
import app.familyaccounts.ui.components.SectionCard
import app.familyaccounts.ui.components.TextInput
import app.familyaccounts.ui.components.TransactionItem
import app.familyaccounts.util.Dates
import app.familyaccounts.util.Money
import kotlinx.coroutines.launch
import java.time.LocalDate

// A fund's balance is what it owes the family: spent for it minus received from it.
// Negative means the family is holding the fund's money.

/** Where a fund stands, in words. */
data class FundStanding(val label: String, val amount: Long, val hint: String)

fun fundStanding(name: String, balance: Long): FundStanding = when {
    balance < 0 -> FundStanding("You're holding", -balance, "$name money in your wallets")
    balance > 0 -> FundStanding("$name owes you", balance, "Paid from your own pocket, to be given back")
    else -> FundStanding("All settled", 0, "Nothing held and nothing owed")
}

/** The short form, used beside statement lines and in lists. */
fun shortStanding(balance: Long): String = when {
    balance < 0 -> "Holding ${Money.format(-balance)}"
    balance > 0 -> "Owes you ${Money.format(balance)}"
    else -> "Settled"
}

/** Fund money sitting in the family's wallets right now. */
fun heldForFunds(funds: List<FundWithBalance>): Long = funds.sumOf { maxOf(0L, -it.balance) }

@Composable
fun FundStandingView(name: String, balance: Long, modifier: Modifier = Modifier) {
    val standing = fundStanding(name, balance)
    Column(modifier) {
        Text(standing.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (standing.amount != 0L) {
            Text(
                Money.format(standing.amount),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        Text(standing.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The two buttons for recording church money. */
@Composable
fun FundButtons(fundId: String?, name: String, nav: Nav) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { nav.addTransaction(TxType.EXPENSE, fundId) },
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary,
            ),
        ) { Text("Spent for $name", maxLines = 1) }
        OutlinedButton(
            onClick = { nav.addTransaction(TxType.INCOME, fundId) },
            modifier = Modifier.weight(1f),
        ) { Text("Received", maxLines = 1) }
    }
}

/** Card on the Home screen. */
@Composable
fun ChurchCard(funds: List<FundWithBalance>, nav: Nav) {
    val shown = funds.filter { !it.fund.archived || it.balance != 0L }
    if (shown.isEmpty()) return
    val single = shown.singleOrNull()
    SectionCard(
        title = "$FUND_ICON " + (single?.fund?.name ?: "Church money"),
        action = {
            TextButton(onClick = { if (single != null) nav.fund(single.fund.id) else nav.funds() }) { Text("Statement") }
        },
    ) {
        if (single != null) {
            FundStandingView(single.fund.name, single.balance)
        } else {
            shown.forEach { f ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { nav.fund(f.fund.id) }
                        .padding(vertical = 6.dp),
                ) {
                    Text(f.fund.name, modifier = Modifier.weight(1f))
                    Text(
                        shortStanding(f.balance),
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val target = shown.firstOrNull { !it.fund.archived } ?: shown.first()
        FundButtons(target.fund.id, if (single != null) single.fund.name else "church", nav)
    }
}

// ---------------------------------------------------------------------------- Funds list

@Composable
fun FundsScreen(familyId: String, nav: Nav) {
    val dao = LocalContainer.current.repo.dao
    val funds by remember(familyId) { dao.fundsWithBalance(familyId) }.collectAsStateWithLifecycle(null)
    var editing by remember { mutableStateOf<Fund?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(
        title = "Church money",
        onBack = { nav.back() },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = "Add fund") }
        },
    ) { padding ->
        val list = funds ?: return@ScreenScaffold // still loading
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Keep church money apart from the family's own. Record what you spend for the church " +
                        "(from its money or your own pocket) and what you receive from it. " +
                        "The balance shows whether you are holding church money or the church owes you.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (list.isEmpty()) {
                item { EmptyState("No funds yet. Tap + to add one, for example “Church”.") }
            }
            items(list, key = { it.fund.id }) { f ->
                SectionCard(modifier = Modifier.clickable { nav.fund(f.fund.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EmojiBadge(FUND_ICON)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                f.fund.name + if (f.fund.archived) " (hidden)" else "",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val standing = fundStanding(f.fund.name, f.balance)
                            Text(
                                if (standing.amount == 0L) standing.label else "${standing.label} ${Money.format(standing.amount)}",
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        IconButton(onClick = { editing = f.fund }) { Icon(Icons.Filled.Edit, contentDescription = "Edit") }
                    }
                }
            }
        }
    }

    if (adding) FundDialog(existing = null, onDismiss = { adding = false })
    editing?.let { FundDialog(existing = it, onDismiss = { editing = null }, onDeleted = { editing = null }) }
}

@Composable
private fun FundDialog(existing: Fund?, onDismiss: () -> Unit, onDeleted: () -> Unit = {}) {
    val container = LocalContainer.current
    val appScope = container.scope
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var hidden by rememberSaveable { mutableStateOf(existing?.archived ?: false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var cannotDelete by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New fund" else "Edit fund") },
        text = {
            Column {
                TextInput(name, { name = it; error = null }, "Name (e.g. Church, Youth fellowship)")
                if (existing != null) {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Hide")
                            Text(
                                "Hidden funds are not offered for new entries",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = hidden, onCheckedChange = { hidden = it })
                    }
                    TextButton(
                        onClick = {
                            appScope.launch {
                                if (container.repo.deleteFund(existing)) onDeleted() else cannotDelete = true
                            }
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    ) { Text("Delete fund", color = MaterialTheme.colorScheme.error) }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val trimmed = name.trim()
                if (trimmed.isEmpty() || trimmed.length > 60) {
                    error = "Enter a name (up to 60 letters)."
                    return@TextButton
                }
                appScope.launch { container.repo.saveFund(existing, trimmed, hidden) }
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (cannotDelete) {
        MessageDialog(
            "Fund has entries",
            "Delete its entries first, or turn on Hide to keep the history but stop using it.",
        ) { cannotDelete = false }
    }
}

// ---------------------------------------------------------------------------- One fund

@Composable
fun FundDetailScreen(familyId: String, fundId: String, nav: Nav) {
    val dao = LocalContainer.current.repo.dao
    val context = LocalContext.current
    val fund by remember(fundId) { dao.fundWithBalance(fundId) }.collectAsStateWithLifecycle(null)
    val rows by remember(fundId) { dao.fundTransactionRows(fundId) }.collectAsStateWithLifecycle(emptyList())
    var editing by rememberSaveable { mutableStateOf(false) }
    val name = fund?.fund?.name ?: "Church"

    // Running balance after each entry, from the oldest one forward.
    val running = remember(rows) {
        var balance = 0L
        rows.asReversed().associate { r ->
            balance += if (r.tx.type == TxType.EXPENSE) r.tx.amountMinor else -r.tx.amountMinor
            r.tx.id to balance
        }
    }

    ScreenScaffold(
        title = name,
        onBack = { nav.back() },
        actions = {
            IconButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "$name money statement")
                        putExtra(Intent.EXTRA_TEXT, statementText(name, rows, running))
                    }
                    context.startActivity(Intent.createChooser(send, "Share statement"))
                },
                enabled = rows.isNotEmpty(),
            ) { Icon(Icons.Filled.Share, contentDescription = "Share statement") }
            IconButton(onClick = { editing = true }, enabled = fund != null) {
                Icon(Icons.Filled.Edit, contentDescription = "Edit fund")
            }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = ListBottomPadding) {
            item {
                SectionCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    FundStandingView(name, fund?.balance ?: 0L)
                    Spacer(Modifier.height(12.dp))
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text("Spent for $name", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(fund?.spent ?: 0L), fontWeight = FontWeight.Medium)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Received from $name", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(fund?.received ?: 0L), fontWeight = FontWeight.Medium)
                        }
                    }
                    if (fund?.fund?.archived != true) {
                        Spacer(Modifier.height(12.dp))
                        FundButtons(fundId, name, nav)
                    }
                }
            }
            if (rows.isEmpty()) {
                item { EmptyState("No entries yet.\nUse the buttons above to record money spent or received.") }
            }
            rows.groupBy { it.tx.occurredOn }.forEach { (day, dayRows) ->
                item(key = "h$day") { ListHeader(Dates.dayLabel(LocalDate.parse(day))) }
                items(dayRows, key = { it.tx.id }) { row ->
                    TransactionItem(row, amountNote = running[row.tx.id]?.let(::shortStanding)) {
                        nav.editTransaction(row.tx.id)
                    }
                    HorizontalDivider(Modifier.padding(start = 68.dp))
                }
            }
        }
    }

    if (editing) {
        fund?.let { f -> FundDialog(existing = f.fund, onDismiss = { editing = false }, onDeleted = { editing = false; nav.back() }) }
    }
}

/** Plain text statement for sharing on WhatsApp or email, oldest entry first. */
fun statementText(name: String, rows: List<TransactionRow>, running: Map<String, Long>): String = buildString {
    appendLine("$name money statement")
    appendLine("Up to ${Dates.short(LocalDate.now())}")
    appendLine()
    var spent = 0L
    var received = 0L
    rows.asReversed().forEach { r ->
        val t = r.tx
        val isSpent = t.type == TxType.EXPENSE
        if (isSpent) spent += t.amountMinor else received += t.amountMinor
        append(Dates.short(LocalDate.parse(t.occurredOn)))
        append(if (isSpent) " · Spent " else " · Received ")
        append(Money.format(t.amountMinor))
        if (t.note.isNotBlank()) append(" · ").append(t.note)
        r.createdByName?.let { append(" · ").append(it) }
        running[t.id]?.let { append(" → ").append(shortStanding(it)) }
        appendLine()
    }
    appendLine()
    appendLine("Total spent for $name: ${Money.format(spent)}")
    appendLine("Total received from $name: ${Money.format(received)}")
    val standing = fundStanding(name, spent - received)
    append(
        when {
            standing.amount == 0L -> "All settled."
            spent > received -> "$name owes us ${Money.format(standing.amount)}."
            else -> "We are holding ${Money.format(standing.amount)} of $name money."
        }
    )
}
