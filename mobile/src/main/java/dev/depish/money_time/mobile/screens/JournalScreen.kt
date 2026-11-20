package dev.depish.money_time.mobile.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.format.formatTotal
import dev.depish.money_time.mobile.components.DeleteSwipeBackground
import dev.depish.money_time.mobile.components.TransactionRow
import dev.depish.money_time.mobile.theme.moneyColors
import dev.depish.money_time.mobile.viewmodel.DayGroup
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import dev.depish.money_time.mobile.viewmodel.MonthSummary

@Composable
fun JournalScreen(
    viewModel: MobileFinanceViewModel,
    onEditTransaction: (String) -> Unit,
    onDeleteRequested: (TransactionEntity) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val days by viewModel.journal.collectAsStateWithLifecycle()
    val summary by viewModel.monthSummary.collectAsStateWithLifecycle()

    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "summary") { MonthSummaryCard(summary) }

        if (days.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Записей пока нет",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        days.forEach { day ->
            item(key = "header-${day.label}") { DayHeader(day) }
            items(day.items, key = { it.transaction.id }) { entry ->
                SwipeToDelete(onDelete = { onDeleteRequested(entry.transaction) }) {
                    TransactionRow(
                        entry = entry,
                        onClick = { onEditTransaction(entry.transaction.id) },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

/**
 * A dismissed row is not removed from the list here: the delete tombstones it and the journal flow
 * re-emits without it. The state is reset so the row is never left blank if the flow is slow.
 */
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onDelete()
            // The row is gone once the journal flow re-emits; the reset covers the frames until then.
            state.reset()
        }
    }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = { DeleteSwipeBackground() },
    ) {
        content()
    }
}

@Composable
private fun MonthSummaryCard(summary: MonthSummary) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Этот месяц",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SummaryCell("Расход", summary.expense, MaterialTheme.moneyColors.expense)
                SummaryCell("Доход", summary.income, MaterialTheme.moneyColors.income)
                SummaryCell(
                    label = "Баланс",
                    total = summary.balance,
                    color = if (summary.balance.baseMinor < 0) {
                        MaterialTheme.moneyColors.expense
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    signed = true,
                )
            }
            MissingRatesNote(summary.missingCurrencies, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Says which currencies are left out of the totals, instead of silently counting them as zero. */
@Composable
fun MissingRatesNote(missingCurrencies: Set<String>, modifier: Modifier = Modifier) {
    if (missingCurrencies.isEmpty()) return
    Text(
        text = "* Без учёта ${missingCurrencies.sorted().joinToString(", ")}: нет курса. " +
            "Обновите курсы в настройках.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
private fun SummaryCell(label: String, total: ConvertedTotal, color: Color, signed: Boolean = false) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = if (signed) signedTotal(total) else formatTotal(total) + incompleteMark(total),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}

/** "+1 200 руб.", "≈ −35,40 руб.": the sign goes after the "≈", next to the number. */
private fun signedTotal(total: ConvertedTotal): String {
    val sign = when {
        total.baseMinor > 0 -> "+"
        total.baseMinor < 0 -> "−"
        else -> ""
    }
    val magnitude = total.copy(baseMinor = kotlin.math.abs(total.baseMinor), approximate = false)
    return (if (total.approximate) "≈ " else "") + sign + formatTotal(magnitude) + incompleteMark(total)
}

/** Points at [MissingRatesNote] when part of a total could not be converted. */
private fun incompleteMark(total: ConvertedTotal): String = if (total.isComplete) "" else " *"

@Composable
private fun DayHeader(day: DayGroup) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = day.label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (day.income.baseMinor > 0 || !day.income.isComplete) {
                Text(
                    text = dayTotal("+", day.income),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.moneyColors.income,
                )
            }
            if (day.expense.baseMinor > 0 || !day.expense.isComplete) {
                Text(
                    text = dayTotal("−", day.expense),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.moneyColors.expense,
                )
            }
        }
    }
}

private fun dayTotal(sign: String, total: ConvertedTotal): String =
    (if (total.approximate) "≈ " else "") + sign +
        formatTotal(total.copy(approximate = false)) + incompleteMark(total)
