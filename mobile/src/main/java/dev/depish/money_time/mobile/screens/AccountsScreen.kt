package dev.depish.money_time.mobile.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatTotal
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.mobile.theme.moneyColors
import dev.depish.money_time.mobile.viewmodel.AccountUi
import dev.depish.money_time.mobile.viewmodel.AccountsViewModel

/**
 * Balances of all accounts, each in its own currency, and their sum in the base currency on top.
 * The order set here is the order of every account picker.
 */
@Composable
fun AccountsScreen(
    viewModel: AccountsViewModel,
    onEditAccount: (String) -> Unit,
    onAddAccount: () -> Unit,
    onTransfer: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.accounts.collectAsStateWithLifecycle()

    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "total") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Всего на счетах",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = formatTotal(ui.total) + if (ui.total.isComplete) "" else " *",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (ui.total.baseMinor < 0) {
                            MaterialTheme.moneyColors.expense
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    MissingRatesNote(ui.total.missingCurrencies, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }

        items(ui.active, key = { it.account.id }) { row ->
            val index = ui.active.indexOf(row)
            AccountRow(
                row = row,
                onClick = { onEditAccount(row.account.id) },
                trailing = {
                    Row {
                        IconButton(onClick = { viewModel.move(row.account.id, -1) }, enabled = index > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Выше")
                        }
                        IconButton(
                            onClick = { viewModel.move(row.account.id, +1) },
                            enabled = index < ui.active.lastIndex,
                        ) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Ниже")
                        }
                    }
                },
                modifier = Modifier.animateItem(),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }

        item(key = "actions") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = onAddAccount, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Новый счёт")
                }
                OutlinedButton(
                    onClick = onTransfer,
                    enabled = ui.active.size > 1,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Перевод")
                }
            }
        }

        if (ui.archived.isNotEmpty()) {
            item(key = "archive-header") {
                Text(
                    text = "Архив",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
                Text(
                    text = "Не входят в «Всего» и не предлагаются при вводе",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            items(ui.archived, key = { "archived-${it.account.id}" }) { row ->
                AccountRow(
                    row = row,
                    onClick = null,
                    dimmed = true,
                    trailing = {
                        TextButton(onClick = { viewModel.setArchived(row.account.id, archived = false) }) {
                            Text("Вернуть")
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun AccountRow(
    row: AccountUi,
    onClick: (() -> Unit)?,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
) {
    val account = row.account
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            headlineColor = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        ),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIconFor(account.icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        headlineContent = { Text(account.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(
                    text = formatAmount(row.balanceMinor, account.currency),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (row.balanceMinor < 0) {
                        MaterialTheme.moneyColors.expense
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                // A foreign balance also in the base currency, so accounts can be compared at a glance.
                row.inBase?.let { Text("≈ ${formatAmount(it)}", style = MaterialTheme.typography.bodySmall) }
            }
        },
        trailingContent = trailing,
    )
}
