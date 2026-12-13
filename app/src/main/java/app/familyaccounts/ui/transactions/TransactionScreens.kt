package app.familyaccounts.ui.transactions

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.familyaccounts.data.MonthTotals
import app.familyaccounts.data.Transaction
import app.familyaccounts.data.TxType
import app.familyaccounts.ui.Nav
import app.familyaccounts.ui.components.AmountField
import app.familyaccounts.ui.components.ChipPicker
import app.familyaccounts.ui.components.ConfirmDialog
import app.familyaccounts.ui.components.DateField
import app.familyaccounts.ui.components.EmptyState
import app.familyaccounts.ui.components.FUND_ICON
import app.familyaccounts.ui.components.FieldLabel
import app.familyaccounts.ui.components.ListBottomPadding
import app.familyaccounts.ui.components.ListHeader
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.components.MonthSwitcher
import app.familyaccounts.ui.components.ScreenScaffold
import app.familyaccounts.ui.components.SyncButton
import app.familyaccounts.ui.components.TextInput
import app.familyaccounts.ui.components.TransactionItem
import app.familyaccounts.ui.components.WalletChips
import app.familyaccounts.ui.theme.LocalMoneyColors
import app.familyaccounts.util.Dates
import app.familyaccounts.util.Money
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.launch

private enum class Filter(val label: String, val type: String?) {
    ALL("All", null),
    EXPENSE("Expenses", TxType.EXPENSE),
    INCOME("Income", TxType.INCOME),
    TRANSFER("Transfers", TxType.TRANSFER),
    CHURCH("$FUND_ICON Church", null);

    fun matches(tx: Transaction): Boolean = when (this) {
        ALL -> true
        CHURCH -> tx.fundId != null
        else -> tx.type == type && tx.fundId == null
    }
}

@Composable
fun TransactionsScreen(familyId: String, month: YearMonth, onMonthChange: (YearMonth) -> Unit, nav: Nav) {
    val dao = LocalContainer.current.repo.dao
    val (from, to) = Dates.range(month)
    val rows by remember(familyId, month) { dao.transactionRows(familyId, from, to) }
        .collectAsStateWithLifecycle(emptyList())
    val totals by remember(familyId, month) { dao.monthTotals(familyId, from, to) }
        .collectAsStateWithLifecycle(MonthTotals(0, 0))
    val funds by remember(familyId) { dao.funds(familyId) }.collectAsStateWithLifecycle(emptyList())
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val money = LocalMoneyColors.current
    val filters = Filter.entries.filter { it != Filter.CHURCH || funds.isNotEmpty() || filter == Filter.CHURCH }

    val shown = rows.filter { filter.matches(it.tx) }
    val byDay = shown.groupBy { it.tx.occurredOn }

    ScreenScaffold(
        title = "History",
        isTab = true,
        actions = { SyncButton() },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (filter == Filter.CHURCH) {
                        nav.addTransaction(TxType.EXPENSE, funds.firstOrNull { !it.archived }?.id)
                    } else {
                        nav.addTransaction(filter.type ?: TxType.EXPENSE)
                    }
                },
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add")
            }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = ListBottomPadding) {
            item { MonthSwitcher(month, onMonthChange, Modifier.padding(horizontal = 8.dp)) }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("In ${Money.format(totals.income)}", color = money.income, style = MaterialTheme.typography.bodyMedium)
                    Text("Out ${Money.format(totals.expense)}", color = money.expense, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    filters.forEach { f ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                    }
                }
            }
            if (shown.isEmpty()) {
                item { EmptyState("No entries for ${Dates.monthLabel(month)}.") }
            }
            byDay.forEach { (day, dayRows) ->
                // The day's total is the family's own money only.
                val net = dayRows.filter { it.tx.fundId == null }.sumOf {
                    when (it.tx.type) {
                        TxType.INCOME -> it.tx.amountMinor
                        TxType.EXPENSE -> -it.tx.amountMinor
                        else -> 0L
                    }
                }
                item(key = "h$day") {
                    ListHeader(Dates.dayLabel(LocalDate.parse(day)), if (net != 0L) Money.format(net, signed = true) else null)
                }
                items(dayRows, key = { it.tx.id }) { row ->
                    TransactionItem(row) { nav.editTransaction(row.tx.id) }
                    HorizontalDivider(Modifier.padding(start = 68.dp))
                }
            }
        }
    }
}

@Composable
fun EditTransactionScreen(familyId: String, id: String?, initialType: String?, nav: Nav, initialFundId: String? = null) {
    val repo = LocalContainer.current.repo
    val scope = rememberCoroutineScope()
    val wallets by remember(familyId) { repo.dao.wallets(familyId) }.collectAsStateWithLifecycle(emptyList())
    val categories by remember(familyId) { repo.dao.categories(familyId) }.collectAsStateWithLifecycle(emptyList())
    val funds by remember(familyId) { repo.dao.funds(familyId) }.collectAsStateWithLifecycle(emptyList())

    var loaded by rememberSaveable { mutableStateOf(id == null) }
    var type by rememberSaveable { mutableStateOf(initialType ?: TxType.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf("") }
    var walletId by rememberSaveable { mutableStateOf<String?>(null) }
    var toWalletId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    // Set when the entry is church money: spent for the church or received from it.
    var fundId by rememberSaveable { mutableStateOf(initialFundId) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var note by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(id) {
        if (id != null && !loaded) {
            repo.dao.transaction(id)?.let { tx ->
                type = tx.type
                amount = Money.toInput(tx.amountMinor)
                walletId = tx.walletId
                toWalletId = tx.toWalletId
                categoryId = tx.categoryId
                fundId = tx.fundId
                date = LocalDate.parse(tx.occurredOn)
                note = tx.note
            }
            loaded = true
        }
    }

    val usableWallets = wallets.filter { !it.archived || it.id == walletId || it.id == toWalletId }
    // Pick a wallet by default so a quick expense needs only an amount and a category.
    LaunchedEffect(loaded, usableWallets.size) {
        if (loaded && walletId == null) walletId = usableWallets.firstOrNull { !it.archived }?.id
    }
    val kind = if (type == TxType.INCOME) TxType.INCOME else TxType.EXPENSE
    val usableCategories = categories.filter { it.kind == kind && (!it.archived || it.id == categoryId) }
    val usableFunds = funds.filter { !it.archived || it.id == fundId }
    val fund = fundId?.let { fid -> funds.firstOrNull { it.id == fid } }
    val isFund = fundId != null && type != TxType.TRANSFER

    fun save() {
        val minor = Money.parse(amount)
        error = when {
            minor == null || minor <= 0 -> "Enter an amount."
            walletId == null -> "Choose a wallet."
            type == TxType.TRANSFER && toWalletId == null -> "Choose where the money went."
            type == TxType.TRANSFER && toWalletId == walletId -> "Pick two different wallets."
            isFund && usableFunds.none { it.id == fundId } -> "Choose which fund this is for."
            type != TxType.TRANSFER && !isFund && usableCategories.none { it.id == categoryId } -> "Choose a category."
            else -> null
        }
        if (error != null || minor == null) return
        scope.launch {
            repo.saveTransaction(id, type, minor, walletId!!, toWalletId, categoryId, date, note, if (isFund) fundId else null)
            nav.back()
        }
    }

    val fundName = fund?.name ?: "church"
    val title = when {
        id != null -> "Edit entry"
        isFund && type == TxType.INCOME -> "Received from $fundName"
        isFund -> "Spent for $fundName"
        type == TxType.INCOME -> "Add income"
        type == TxType.TRANSFER -> "Move money"
        else -> "Add expense"
    }

    ScreenScaffold(
        title = title,
        onBack = { nav.back() },
        actions = {
            if (id != null) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            if (usableFunds.isNotEmpty() || isFund) {
                FundSwitch(
                    label = if (usableFunds.size == 1) "${usableFunds[0].name} money" else "Church / fund money",
                    checked = isFund,
                    onCheckedChange = { on ->
                        if (on) {
                            fundId = usableFunds.firstOrNull { !it.archived }?.id ?: usableFunds.first().id
                            if (type == TxType.TRANSFER) type = TxType.EXPENSE
                        } else {
                            fundId = null
                        }
                        categoryId = null
                    },
                )
                Spacer(Modifier.height(12.dp))
            }
            val types = if (isFund) {
                listOf(TxType.EXPENSE to "Spent for $fundName", TxType.INCOME to "Received")
            } else {
                listOf(TxType.EXPENSE to "Expense", TxType.INCOME to "Income", TxType.TRANSFER to "Transfer")
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                types.forEachIndexed { i, (t, label) ->
                    SegmentedButton(
                        selected = type == t,
                        onClick = {
                            if (type != t) {
                                type = t
                                categoryId = null
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, types.size),
                    ) { Text(label, maxLines = 1) }
                }
            }
            if (isFund) {
                Text(
                    if (type == TxType.INCOME) {
                        "Money $fundName gave you: an advance, an offering to look after, or paying you back."
                    } else {
                        "Things you bought for $fundName, from its money or your own pocket."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            AmountField(amount, { amount = it }, "Amount", big = true, isError = error == "Enter an amount.")

            if (isFund && usableFunds.size > 1) {
                FieldLabel("Fund")
                ChipPicker(
                    items = usableFunds,
                    selected = { it.id == fundId },
                    label = { "$FUND_ICON ${it.name}" },
                    onSelect = { fundId = it.id },
                )
            }

            if (type != TxType.TRANSFER && !isFund) {
                FieldLabel("Category")
                ChipPicker(
                    items = usableCategories,
                    selected = { it.id == categoryId },
                    label = { "${it.icon} ${it.name}".trim() },
                    onSelect = { categoryId = it.id },
                )
            }

            FieldLabel(if (type == TxType.TRANSFER) "From wallet" else if (type == TxType.INCOME) "Into wallet" else "Paid from")
            WalletChips(usableWallets, walletId, { walletId = it })

            if (type == TxType.TRANSFER) {
                FieldLabel("To wallet")
                WalletChips(usableWallets.filter { it.id != walletId }, toWalletId, { toWalletId = it })
            }

            FieldLabel("Date")
            DateField(date, { date = it })
            Spacer(Modifier.height(12.dp))
            TextInput(note, { note = it }, "Note (optional)", singleLine = false)

            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = ::save, modifier = Modifier.fillMaxWidth().height(52.dp), enabled = loaded) {
                Text("Save")
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete && id != null) {
        ConfirmDialog(
            title = "Delete this entry?",
            text = "It will be removed from both phones.",
            confirmLabel = "Delete",
            onConfirm = {
                scope.launch {
                    repo.deleteTransaction(id)
                    nav.back()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun FundSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (checked) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(FUND_ICON, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Not counted in family income, spending or budgets",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}
