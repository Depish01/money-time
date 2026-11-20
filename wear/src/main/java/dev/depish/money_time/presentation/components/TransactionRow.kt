package dev.depish.money_time.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwipeToReveal
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberRevealState
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatRelativeTime

@Composable
fun TransactionRow(
    transaction: TransactionEntity,
    category: CategoryEntity?,
    currency: String,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val revealState = rememberRevealState()
    val isExpense = transaction.type == TransactionType.EXPENSE.storageValue
    val isTransfer = transaction.type == TransactionType.TRANSFER.storageValue
    // A transfer moves money between own accounts: neutral colour and no sign.
    val amountColor = when {
        isTransfer -> MaterialTheme.colorScheme.onSurface
        isExpense -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val sign = when {
        isTransfer -> ""
        isExpense -> "-"
        else -> "+"
    }

    SwipeToReveal(
        revealState = revealState,
        modifier = modifier.fillMaxWidth(),
        primaryAction = {
            PrimaryActionButton(
                onClick = onDelete,
                icon = { Icon(Icons.Filled.Delete, contentDescription = "Удалить") },
                text = { Text("Удалить") },
            )
        },
        onSwipePrimaryAction = onDelete,
    ) {
        Card(onClick = {}, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (isTransfer) Icons.Filled.SwapHoriz else categoryIconFor(category?.icon ?: ""),
                    contentDescription = if (isTransfer) "Перевод" else category?.name ?: "",
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$sign${formatAmount(transaction.amountMinor, currency)}",
                        color = amountColor,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isTransfer) "Перевод" else category?.name ?: "",
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = formatRelativeTime(transaction.timestamp),
                    fontSize = 9.sp,
                    maxLines = 1,
                )
            }
        }
    }
}
