package app.familyaccounts.ui.loans

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.familyaccounts.data.Loan
import app.familyaccounts.data.LoanDirection
import app.familyaccounts.data.LoanEntryKind
import app.familyaccounts.data.LoanWithTotals
import app.familyaccounts.data.Wallet
import app.familyaccounts.ui.Nav
import app.familyaccounts.ui.components.AmountField
import app.familyaccounts.ui.components.BigAmount
import app.familyaccounts.ui.components.ConfirmDialog
import app.familyaccounts.ui.components.DateField
import app.familyaccounts.ui.components.EmojiBadge
import app.familyaccounts.ui.components.EmptyState
import app.familyaccounts.ui.components.FieldLabel
import app.familyaccounts.ui.components.ListHeader
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.components.ScreenScaffold
import app.familyaccounts.ui.components.SectionCard
import app.familyaccounts.ui.components.SyncButton
import app.familyaccounts.ui.components.TextInput
import app.familyaccounts.ui.components.WalletChips
import app.familyaccounts.ui.theme.LocalMoneyColors
import app.familyaccounts.util.Dates
import app.familyaccounts.util.Money
import kotlinx.coroutines.launch
import java.time.LocalDate

private fun directionLabel(direction: String) =
    if (direction == LoanDirection.GIVEN) "We lent" else "We borrowed"

@Composable
fun LoansScreen(familyId: String, nav: Nav) {
    val dao = LocalContainer.current.repo.dao
    val loans by remember(familyId) { dao.loansWithTotals(familyId) }.collectAsStateWithLifecycle(emptyList())
    val money = LocalMoneyColors.current
    val open = loans.filter { !it.loan.closed }
    val closed = loans.filter { it.loan.closed }
    val owedToUs = open.filter { it.loan.direction == LoanDirection.GIVEN }.sumOf { it.outstanding }
    val weOwe = open.filter { it.loan.direction == LoanDirection.TAKEN }.sumOf { it.outstanding }

    ScreenScaffold(
        title = "Loans",
        isTab = true,
        actions = { SyncButton() },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = nav::newLoan,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New loan") },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                SectionCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Row {
                        BigAmount("Others owe us", owedToUs, money.income, Modifier.weight(1f))
                        BigAmount("We owe others", weOwe, money.expense, Modifier.weight(1f))
                    }
                }
            }
            if (loans.isEmpty()) {
                item {
                    EmptyState(
                        "Keep track of money you lend to or borrow from relatives and friends.\n" +
                            "Tap New loan to add one.",
                    )
                }
            }
            if (open.isNotEmpty()) {
                item { ListHeader("Open") }
                items(open, key = { it.loan.id }) { LoanRow(it) { nav.loan(it.loan.id) } }
            }
            if (closed.isNotEmpty()) {
                item { ListHeader("Settled") }
                items(closed, key = { it.loan.id }) { LoanRow(it) { nav.loan(it.loan.id) } }
            }
        }
    }
}

@Composable
private fun LoanRow(item: LoanWithTotals, onClick: () -> Unit) {
    val money = LocalMoneyColors.current
    val given = item.loan.direction == LoanDirection.GIVEN
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiBadge(if (given) "↗️" else "↙️")
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.loan.person, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${directionLabel(item.loan.direction)} ${Money.format(item.principal)} · repaid ${Money.format(item.repaid)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.principal > 0 && !item.loan.closed) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { (item.repaid.toFloat() / item.principal).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (item.loan.closed) "Settled" else Money.format(item.outstanding),
                fontWeight = FontWeight.SemiBold,
                color = when {
                    item.loan.closed -> MaterialTheme.colorScheme.onSurfaceVariant
                    given -> money.income
                    else -> money.expense
                },
            )
            if (!item.loan.closed) {
                Text("left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun NewLoanScreen(familyId: String, nav: Nav) {
    val repo = LocalContainer.current.repo
    val scope = rememberCoroutineScope()
    val wallets by remember(familyId) { repo.dao.wallets(familyId) }.collectAsStateWithLifecycle(emptyList())
    var direction by rememberSaveable { mutableStateOf(LoanDirection.GIVEN) }
    var person by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var walletId by rememberSaveable { mutableStateOf<String?>(null) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var note by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    ScreenScaffold(title = "New loan", onBack = { nav.back() }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            val options = listOf(LoanDirection.GIVEN to "We lent money", LoanDirection.TAKEN to "We borrowed")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, (d, label) ->
                    SegmentedButton(
                        selected = direction == d,
                        onClick = { direction = d },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.height(16.dp))
            TextInput(
                person, { person = it },
                if (direction == LoanDirection.GIVEN) "Who did you lend to?" else "Who did you borrow from?",
                capitalization = KeyboardCapitalization.Words,
            )
            Spacer(Modifier.height(8.dp))
            AmountField(amount, { amount = it }, "Amount", big = true)
            FieldLabel(if (direction == LoanDirection.GIVEN) "Money went out of" else "Money came into")
            WalletChips(wallets.filter { !it.archived }, walletId, { walletId = it }, allowNone = true)
            FieldLabel("Date")
            DateField(date, { date = it })
            Spacer(Modifier.height(12.dp))
            TextInput(note, { note = it }, "Note (optional)", singleLine = false)
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(16.dp))
            Button(
                modifier = Modifier.fillMaxWidth().height(52.dp),
                onClick = {
                    val minor = Money.parse(amount)
                    error = when {
                        person.isBlank() -> "Enter the person's name."
                        minor == null || minor <= 0 -> "Enter an amount."
                        else -> null
                    }
                    if (error == null && minor != null) {
                        scope.launch {
                            val id = repo.createLoan(person, direction, minor, walletId, date, note)
                            nav.loan(id)
                        }
                    }
                },
            ) { Text("Save") }
        }
    }
}

@Composable
fun LoanDetailScreen(familyId: String, loanId: String, nav: Nav) {
    val repo = LocalContainer.current.repo
    val scope = rememberCoroutineScope()
    val money = LocalMoneyColors.current
    val item by remember(loanId) { repo.dao.loanWithTotals(loanId) }.collectAsStateWithLifecycle(null)
    val entries by remember(loanId) { repo.dao.loanEntries(loanId) }.collectAsStateWithLifecycle(emptyList())
    val wallets by remember(familyId) { repo.dao.wallets(familyId) }.collectAsStateWithLifecycle(emptyList())
    var entryKind by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var deleteEntryId by rememberSaveable { mutableStateOf<String?>(null) }

    val current = item
    if (current == null || current.loan.deleted) {
        ScreenScaffold(title = "Loan", onBack = { nav.back() }) { padding ->
            EmptyState("This loan was deleted.", Modifier.padding(padding))
        }
        return
    }
    val loan = current.loan
    val given = loan.direction == LoanDirection.GIVEN

    ScreenScaffold(
        title = loan.person,
        onBack = { nav.back() },
        actions = {
            IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, contentDescription = "Edit") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                SectionCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        if (given) "${loan.person} owes us" else "We owe ${loan.person}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        Money.format(current.outstanding),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (given) money.income else money.expense,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${directionLabel(loan.direction)} ${Money.format(current.principal)} · repaid ${Money.format(current.repaid)}")
                    if (loan.note.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(loan.note, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (loan.closed) {
                        Spacer(Modifier.height(4.dp))
                        Text("✅ Settled", color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { entryKind = LoanEntryKind.REPAYMENT }, modifier = Modifier.weight(1f)) {
                            Text(if (given) "Got money back" else "Paid back")
                        }
                        FilledTonalButton(onClick = { entryKind = LoanEntryKind.PRINCIPAL }, modifier = Modifier.weight(1f)) {
                            Text(if (given) "Lent more" else "Borrowed more")
                        }
                    }
                    OutlinedButton(
                        onClick = { scope.launch { repo.updateLoan(loan, closed = !loan.closed) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (loan.closed) "Reopen" else "Mark as settled") }
                }
            }
            item { ListHeader("History") }
            if (entries.isEmpty()) item { EmptyState("No entries.") }
            items(entries, key = { it.entry.id }) { row ->
                val e = row.entry
                val isRepay = e.kind == LoanEntryKind.REPAYMENT
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                isRepay && given -> "Got back"
                                isRepay -> "Paid back"
                                given -> "Lent"
                                else -> "Borrowed"
                            } + " · " + Dates.dayLabel(LocalDate.parse(e.occurredOn)),
                        )
                        val sub = listOfNotNull(e.note.takeIf { it.isNotBlank() }, row.walletName, row.createdByName)
                        if (sub.isNotEmpty()) {
                            Text(
                                sub.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(Money.format(e.amountMinor), fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { deleteEntryId = e.id }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete entry", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(Modifier.padding(start = 16.dp))
            }
        }
    }

    entryKind?.let { kind ->
        LoanEntryDialog(
            loan = loan,
            kind = kind,
            wallets = wallets.filter { !it.archived },
            suggested = if (kind == LoanEntryKind.REPAYMENT) current.outstanding else 0,
            onSave = { amount, walletId, date, note ->
                entryKind = null
                scope.launch {
                    repo.addLoanEntry(loan, kind, amount, walletId, date, note)
                    if (kind == LoanEntryKind.REPAYMENT && amount >= current.outstanding && !loan.closed) {
                        repo.updateLoan(loan, closed = true)
                    }
                }
            },
            onDismiss = { entryKind = null },
        )
    }
    if (editing) {
        EditLoanDialog(loan, onSave = { person, note ->
            editing = false
            scope.launch { repo.updateLoan(loan, person = person, note = note) }
        }, onDismiss = { editing = false })
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this loan?",
            text = "The loan and all its entries will be removed from both phones.",
            confirmLabel = "Delete",
            onConfirm = {
                scope.launch {
                    repo.deleteLoan(loan)
                    nav.back()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
    deleteEntryId?.let { id ->
        ConfirmDialog(
            title = "Delete this entry?",
            text = "It will be removed from both phones.",
            confirmLabel = "Delete",
            onConfirm = { scope.launch { repo.deleteLoanEntry(id) } },
            onDismiss = { deleteEntryId = null },
        )
    }
}

@Composable
private fun LoanEntryDialog(
    loan: Loan,
    kind: String,
    wallets: List<Wallet>,
    suggested: Long,
    onSave: (Long, String?, LocalDate, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val given = loan.direction == LoanDirection.GIVEN
    val repay = kind == LoanEntryKind.REPAYMENT
    var amount by rememberSaveable { mutableStateOf(if (suggested > 0) Money.toInput(suggested) else "") }
    var walletId by rememberSaveable { mutableStateOf<String?>(null) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var note by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val moneyIn = (given && repay) || (!given && !repay)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    repay && given -> "${loan.person} paid back"
                    repay -> "We paid back ${loan.person}"
                    given -> "Lent more to ${loan.person}"
                    else -> "Borrowed more from ${loan.person}"
                },
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AmountField(amount, { amount = it; error = false }, "Amount", isError = error)
                FieldLabel(if (moneyIn) "Money came into" else "Money went out of")
                WalletChips(wallets, walletId, { walletId = it }, allowNone = true)
                FieldLabel("Date")
                DateField(date, { date = it })
                Spacer(Modifier.height(8.dp))
                TextInput(note, { note = it }, "Note (optional)")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = Money.parse(amount)
                if (v == null || v <= 0) error = true else onSave(v, walletId, date, note)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EditLoanDialog(loan: Loan, onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    var person by rememberSaveable { mutableStateOf(loan.person) }
    var note by rememberSaveable { mutableStateOf(loan.note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit loan") },
        text = {
            Column {
                TextInput(person, { person = it }, "Person", capitalization = KeyboardCapitalization.Words)
                Spacer(Modifier.height(8.dp))
                TextInput(note, { note = it }, "Note", singleLine = false)
            }
        },
        confirmButton = {
            TextButton(enabled = person.isNotBlank(), onClick = { onSave(person, note) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
