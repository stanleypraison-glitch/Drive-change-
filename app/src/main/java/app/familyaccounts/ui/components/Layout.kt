package app.familyaccounts.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.familyaccounts.data.TransactionRow
import app.familyaccounts.data.TxType
import app.familyaccounts.ui.theme.LocalMoneyColors
import app.familyaccounts.util.Money

/**
 * Screen frame with a top bar. Tab screens sit above the bottom navigation bar,
 * which already handles the system bar at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    isTab: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        contentWindowInsets = if (isTab) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = floatingActionButton,
        content = content,
    )
}

/** Round badge with an emoji, used for categories and wallets. */
@Composable
fun EmojiBadge(emoji: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji.ifBlank { "•" }, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun TransactionItem(
    row: TransactionRow,
    horizontalPadding: Dp = 16.dp,
    amountNote: String? = null,
    onClick: () -> Unit,
) {
    val tx = row.tx
    val fund = tx.fundId?.let { row.fundName ?: "Church" }
    val title = when {
        tx.type == TxType.TRANSFER -> "Transfer"
        fund != null && tx.type == TxType.INCOME -> "Received from $fund"
        fund != null -> "Spent for $fund"
        else -> row.categoryName ?: "No category"
    }
    val walletText = when (tx.type) {
        TxType.TRANSFER -> "${row.walletName ?: "?"} → ${row.toWalletName ?: "?"}"
        else -> row.walletName ?: ""
    }
    val subtitle = listOfNotNull(
        tx.note.takeIf { it.isNotBlank() },
        walletText.takeIf { it.isNotBlank() },
        row.createdByName,
    ).joinToString(" · ")
    val sign = when (tx.type) {
        TxType.INCOME -> 1L
        TxType.EXPENSE -> -1L
        else -> 0L
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiBadge(
            when {
                tx.type == TxType.TRANSFER -> "🔁"
                fund != null -> FUND_ICON
                else -> row.categoryIcon ?: ""
            }
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (sign == 0L) Money.format(tx.amountMinor) else Money.format(sign * tx.amountMinor, signed = true),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                // Church money is not the family's income or spending, so it is not shown green or red.
                color = if (fund != null) LocalMoneyColors.current.neutral else amountColor(tx.type),
            )
            if (amountNote != null) {
                Text(amountNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

const val FUND_ICON = "⛪"

@Composable
fun ListHeader(text: String, trailing: String? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

val ListBottomPadding = PaddingValues(bottom = 96.dp)
