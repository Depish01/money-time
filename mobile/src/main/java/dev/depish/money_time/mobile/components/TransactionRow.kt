package dev.depish.money_time.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatTime
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.mobile.theme.moneyColors
import dev.depish.money_time.mobile.viewmodel.TransactionUi

@Composable
fun TransactionRow(
    entry: TransactionUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // A transfer moves money between own accounts: neither red nor green, and no sign.
    val amountColor = when {
        entry.isTransfer -> MaterialTheme.colorScheme.onSurface
        entry.isExpense -> MaterialTheme.moneyColors.expense
        else -> MaterialTheme.moneyColors.income
    }
    val sign = when {
        entry.isTransfer -> ""
        entry.isExpense -> "−"
        else -> "+"
    }
    val note = entry.transaction.note?.takeIf { it.isNotBlank() }

    ListItem(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (entry.isTransfer) Icons.Filled.SwapHoriz else categoryIconFor(entry.category?.icon.orEmpty()),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        headlineContent = {
            Text(
                text = if (entry.isTransfer) "Перевод" else entry.category?.name ?: "Без категории",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            // "12:30 · Карта → Наличные · заметка"; the account only once there is more than one.
            val where = when {
                entry.isTransfer -> "${entry.account?.name ?: "?"} → ${entry.toAccount?.name ?: "?"}"
                entry.showAccount -> entry.account?.name
                else -> null
            }
            Text(
                text = listOfNotNull(formatTime(entry.transaction.timestamp), where, note).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            val toAmount = entry.transaction.toAmountMinor
            val toCurrency = entry.toAccount?.currency
            Text(
                text = if (entry.isTransfer && toAmount != null && toCurrency != null && toCurrency != entry.currency) {
                    // Between currencies both sides matter: "10 $ → 29,90 руб.".
                    "${formatAmount(entry.transaction.amountMinor, entry.currency)} → ${formatAmount(toAmount, toCurrency)}"
                } else {
                    "$sign${formatAmount(entry.transaction.amountMinor, entry.currency)}"
                },
                color = amountColor,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
        },
    )
}

/** Red background revealed while a row is being swiped away. */
@Composable
fun DeleteSwipeBackground(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = "Удалить",
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}
