package app.familyaccounts.ui.more

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Church
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.familyaccounts.BuildConfig
import app.familyaccounts.data.AppState
import app.familyaccounts.data.Category
import app.familyaccounts.data.TransactionRow
import app.familyaccounts.data.TxType
import app.familyaccounts.data.Wallet
import app.familyaccounts.data.WalletType
import app.familyaccounts.ui.Nav
import app.familyaccounts.ui.components.AmountField
import app.familyaccounts.ui.components.ChipPicker
import app.familyaccounts.ui.components.ConfirmDialog
import app.familyaccounts.ui.components.EmojiBadge
import app.familyaccounts.ui.components.EmptyState
import app.familyaccounts.ui.components.FieldLabel
import app.familyaccounts.ui.components.ListBottomPadding
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.components.MessageDialog
import app.familyaccounts.ui.components.ScreenScaffold
import app.familyaccounts.ui.components.SectionCard
import app.familyaccounts.ui.components.SyncButton
import app.familyaccounts.ui.components.TextInput
import app.familyaccounts.ui.theme.LocalMoneyColors
import app.familyaccounts.util.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@Composable
fun MoreScreen(ready: AppState.Ready, nav: Nav) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = container.repo.dao
    val family by remember(ready.familyId) { dao.family(ready.familyId) }.collectAsStateWithLifecycle(null)
    val members by remember(ready.familyId) { dao.members(ready.familyId) }.collectAsStateWithLifecycle(emptyList())
    val status by container.sync.status.collectAsStateWithLifecycle()
    val pending by container.sync.pendingChanges.collectAsStateWithLifecycle(0)
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(title = "More", isTab = true, actions = { SyncButton() }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard(title = family?.name ?: "Family") {
                Text("Invite code", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val code = family?.inviteCode ?: "…"
                Text(
                    code.chunked(4).joinToString(" "),
                    style = MaterialTheme.typography.headlineMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Your spouse installs the app, creates an account, taps “Join your family” and enters this code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Invite code", code))
                        Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Copy")
                    }
                    FilledTonalButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "Join our family in the Family Accounts app. Invite code: $code",
                            )
                        }
                        context.startActivity(Intent.createChooser(send, "Share invite code"))
                    }) {
                        Icon(Icons.Filled.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Share")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Members", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                members.forEach { m ->
                    Text(
                        "👤 ${m.displayName}" + if (m.userId == ready.session.userId) " (you)" else "",
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }

            SectionCard {
                MenuRow(Icons.Outlined.AccountBalanceWallet, "Wallets", "Cash, bank, UPI, cards", nav::wallets)
                HorizontalDivider()
                MenuRow(Icons.Outlined.Category, "Categories", "Add or rename categories and set budgets", nav::categories)
                HorizontalDivider()
                MenuRow(Icons.Outlined.Church, "Church money", "Money you hold or spend for the church", nav::funds)
                HorizontalDivider()
                MenuRow(Icons.Outlined.FileDownload, "Export to spreadsheet", "All entries as a CSV file") {
                    scope.launch { exportCsv(context, dao.allTransactionRows(ready.familyId)) }
                }
            }

            SectionCard(title = "Sync") {
                val last = status.lastSuccessAt
                Text(
                    when {
                        status.running -> "Syncing…"
                        status.error != null -> status.error!!
                        last != null -> "Last synced " + DateUtils.getRelativeTimeSpanString(last).toString().lowercase()
                        else -> "Not synced yet"
                    },
                    color = if (status.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                if (pending > 0) {
                    Text(
                        "$pending change(s) waiting to upload",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { container.sync.requestSync() }) {
                    Icon(Icons.Outlined.Sync, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Sync now")
                }
            }

            SectionCard(title = "Account") {
                Text(ready.session.email)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { confirmSignOut = true }) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Sign out")
                }
            }

            Text(
                "Family Accounts ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }

    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            text = if (pending > 0) {
                "$pending change(s) on this phone have not uploaded yet and will be lost. Connect to the internet and sync first."
            } else {
                "Your data stays safe online. Sign in again any time to see it."
            },
            confirmLabel = "Sign out",
            onConfirm = {
                scope.launch {
                    container.sync.cancelBackgroundWork()
                    container.session.signOut()
                }
            },
            onDismiss = { confirmSignOut = false },
        )
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null)
    }
}

private suspend fun exportCsv(context: Context, rows: List<TransactionRow>) {
    val file = withContext(Dispatchers.IO) {
        fun cell(s: String?) = "\"" + (s ?: "").replace("\"", "\"\"") + "\""
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, "family-accounts-${LocalDate.now()}.csv")
        f.bufferedWriter().use { w ->
            w.write("﻿") // so Excel and Google Sheets read ₹ and Tamil names correctly
            w.write("Date,Type,Category,Wallet,To wallet,Amount,Note,Added by,Fund\n")
            rows.forEach { r ->
                val t = r.tx
                val signed = when (t.type) {
                    TxType.EXPENSE -> -t.amountMinor
                    else -> t.amountMinor
                }
                w.write(
                    listOf(
                        t.occurredOn,
                        t.type.lowercase().replaceFirstChar { it.uppercase() },
                        cell(r.categoryName),
                        cell(r.walletName),
                        cell(r.toWalletName),
                        java.math.BigDecimal.valueOf(signed, 2).toPlainString(),
                        cell(t.note),
                        cell(r.createdByName),
                        cell(r.tx.fundId?.let { r.fundName ?: "Church" }),
                    ).joinToString(",") + "\n",
                )
            }
        }
        f
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Export entries"))
}

// ---------------------------------------------------------------------------- Wallets

@Composable
fun WalletsScreen(familyId: String, nav: Nav) {
    val repo = LocalContainer.current.repo
    val wallets by remember(familyId) { repo.dao.walletsWithBalance(familyId) }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<Wallet?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val money = LocalMoneyColors.current

    ScreenScaffold(
        title = "Wallets",
        onBack = { nav.back() },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = "Add wallet") }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = ListBottomPadding) {
            item {
                Text(
                    "A wallet is anywhere money is kept: cash at home, a bank account, a UPI app or a credit card.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            items(wallets, key = { it.wallet.id }) { w ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { editing = w.wallet }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EmojiBadge(WalletType.icon(w.wallet.type))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(w.wallet.name + if (w.wallet.archived) " (hidden)" else "")
                        Text(
                            WalletType.label(w.wallet.type),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        Money.format(w.balance),
                        fontWeight = FontWeight.SemiBold,
                        color = if (w.balance < 0) money.expense else MaterialTheme.colorScheme.onSurface,
                    )
                }
                HorizontalDivider(Modifier.padding(start = 68.dp))
            }
        }
    }

    if (adding || editing != null) {
        WalletDialog(
            wallet = editing,
            onDismiss = { adding = false; editing = null },
        )
    }
}

@Composable
private fun WalletDialog(wallet: Wallet?, onDismiss: () -> Unit) {
    val repo = LocalContainer.current.repo
    val appScope = LocalContainer.current.scope
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(wallet?.name ?: "") }
    var type by rememberSaveable { mutableStateOf(wallet?.type ?: WalletType.BANK) }
    val opening = wallet?.openingBalanceMinor ?: 0
    var openingText by rememberSaveable { mutableStateOf(if (opening != 0L) Money.toInput(kotlin.math.abs(opening)) else "") }
    var owed by rememberSaveable { mutableStateOf(opening < 0) }
    var hidden by rememberSaveable { mutableStateOf(wallet?.archived ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (wallet == null) "New wallet" else "Edit wallet") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextInput(name, { name = it }, "Name (e.g. SBI savings)", capitalization = KeyboardCapitalization.Words)
                FieldLabel("Type")
                ChipPicker(
                    items = WalletType.all,
                    selected = { it == type },
                    label = { "${WalletType.icon(it)} ${WalletType.label(it)}" },
                    onSelect = { type = it },
                )
                FieldLabel("Starting balance")
                AmountField(openingText, { openingText = it }, "Balance before you started using the app")
                SwitchRow("This amount is owed (e.g. a card bill)", owed) { owed = it }
                if (wallet != null) SwitchRow("Hide this wallet", hidden) { hidden = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (wallet != null) {
                    TextButton(onClick = {
                        scope.launch {
                            if (repo.deleteWallet(wallet)) onDismiss()
                            else message = "This wallet has entries, so it can't be deleted. Turn on “Hide this wallet” instead."
                        }
                    }) { Text("Delete wallet", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val minor = if (openingText.isBlank()) 0L else Money.parse(openingText)
                when {
                    name.isBlank() -> error = "Enter a name."
                    minor == null -> error = "Check the starting balance."
                    else -> {
                        appScope.launch { repo.saveWallet(wallet, name, type, if (owed) -minor else minor, hidden) }
                        onDismiss()
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    message?.let { MessageDialog("Can't delete", it) { message = null } }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ---------------------------------------------------------------------------- Categories

@Composable
fun CategoriesScreen(familyId: String, nav: Nav) {
    val repo = LocalContainer.current.repo
    val categories by remember(familyId) { repo.dao.categories(familyId) }.collectAsStateWithLifecycle(emptyList())
    var kind by rememberSaveable { mutableStateOf(TxType.EXPENSE) }
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val shown = categories.filter { it.kind == kind }

    ScreenScaffold(
        title = "Categories",
        onBack = { nav.back() },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = "Add category") }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = ListBottomPadding) {
            item {
                val kinds = listOf(TxType.EXPENSE to "Expenses", TxType.INCOME to "Income")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp)) {
                    kinds.forEachIndexed { i, (k, label) ->
                        SegmentedButton(
                            selected = kind == k,
                            onClick = { kind = k },
                            shape = SegmentedButtonDefaults.itemShape(i, kinds.size),
                        ) { Text(label) }
                    }
                }
            }
            if (shown.isEmpty()) item { EmptyState("No categories yet.") }
            items(shown, key = { it.id }) { c ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { editing = c }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EmojiBadge(c.icon)
                    Spacer(Modifier.width(12.dp))
                    Text(c.name + if (c.archived) " (hidden)" else "", modifier = Modifier.weight(1f))
                    if (c.budgetMinor > 0) {
                        Text(
                            "Budget ${Money.format(c.budgetMinor)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        CategoryDialog(category = editing, kind = editing?.kind ?: kind, onDismiss = { adding = false; editing = null })
    }
}

private val suggestedIcons = listOf(
    "🛒", "🥦", "🥛", "🏠", "💡", "🔥", "📱", "⛽", "🚌", "🎓", "🏥", "💊", "👕", "🍽️", "🙏", "🎁",
    "🧹", "🔧", "🛡️", "👶", "🐄", "🌾", "✈️", "🎉", "💼", "🏪", "📈", "💰", "📦",
)

@Composable
private fun CategoryDialog(category: Category?, kind: String, onDismiss: () -> Unit) {
    val repo = LocalContainer.current.repo
    val appScope = LocalContainer.current.scope
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(category?.name ?: "") }
    var icon by rememberSaveable { mutableStateOf(category?.icon ?: "📦") }
    var budget by rememberSaveable {
        mutableStateOf(category?.budgetMinor?.takeIf { it > 0 }?.let(Money::toInput) ?: "")
    }
    var hidden by rememberSaveable { mutableStateOf(category?.archived ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (category == null) "New category" else "Edit category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextInput(name, { name = it }, "Name", capitalization = KeyboardCapitalization.Words)
                FieldLabel("Icon")
                ChipPicker(
                    items = suggestedIcons,
                    selected = { it == icon },
                    label = { it },
                    onSelect = { icon = it },
                )
                if (kind == TxType.EXPENSE) {
                    FieldLabel("Monthly budget (optional)")
                    AmountField(budget, { budget = it }, "Budget")
                }
                if (category != null) SwitchRow("Hide this category", hidden) { hidden = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (category != null) {
                    TextButton(onClick = {
                        scope.launch {
                            if (repo.deleteCategory(category)) onDismiss()
                            else message = "Some entries use this category, so it can't be deleted. Turn on “Hide this category” instead."
                        }
                    }) { Text("Delete category", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val minor = if (budget.isBlank() || kind != TxType.EXPENSE) 0L else Money.parse(budget)
                when {
                    name.isBlank() -> error = "Enter a name."
                    minor == null -> error = "Check the budget amount."
                    else -> {
                        appScope.launch { repo.saveCategory(category, name, kind, icon, minor, hidden) }
                        onDismiss()
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    message?.let { MessageDialog("Can't delete", it) { message = null } }
}
