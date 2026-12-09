package dev.depish.money_time.mobile.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.format.KOPECKS_PER_RUBLE
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatMonthTitle
import dev.depish.money_time.format.formatTotal
import dev.depish.money_time.mobile.theme.moneyColors
import dev.depish.money_time.mobile.viewmodel.CalendarDay
import dev.depish.money_time.mobile.viewmodel.CalendarUi
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import java.time.LocalDate
import java.time.YearMonth

private val WEEKDAY_LETTERS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

/** Room for the day number at the top and two amount lines at the bottom, like a wall calendar. */
private val CELL_HEIGHT = 84.dp

/**
 * The month as a grid: one glance shows which days cost what, and how expenses and incomes line up
 * against the week. A day opens the journal narrowed to it, the same hand-off the chart bars use.
 */
@Composable
fun CalendarScreen(
    viewModel: MobileFinanceViewModel,
    onShowInJournal: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.calendar.collectAsStateWithLifecycle()
    val today = LocalDate.now()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState()),
    ) {
        MonthNavigator(
            month = ui.month,
            onPrevious = { viewModel.shiftCalendarMonth(-1) },
            onNext = { viewModel.shiftCalendarMonth(1) },
        )
        MonthTotals(ui)
        WeekdayHeader()
        CalendarGrid(
            month = ui.month,
            days = ui.days,
            today = today,
            onDayClick = { day ->
                viewModel.showDayInJournal(day)
                onShowInJournal()
            },
        )
        MissingRatesNote(
            missingCurrencies = ui.missingCurrencies,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun MonthNavigator(month: YearMonth, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Предыдущий месяц")
        }
        Text(text = formatMonthTitle(month), style = MaterialTheme.typography.titleMedium)
        // Nothing has been booked in the future, so the forward step stops at the current month.
        IconButton(onClick = onNext, enabled = month < YearMonth.now()) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Следующий месяц")
        }
    }
}

/** The month's three measures side by side: spent, earned, and what stayed. */
@Composable
private fun MonthTotals(ui: CalendarUi) {
    val balance = ui.incomeTotal - ui.expenseTotal
    val balanceText = (if (balance.baseMinor > 0) "+" else "") + formatTotal(balance)
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        TotalColumn(
            label = "Расход",
            value = formatTotal(ui.expenseTotal),
            valueColor = MaterialTheme.moneyColors.expense,
            modifier = Modifier.weight(1f),
        )
        TotalColumn(
            label = "Доход",
            value = formatTotal(ui.incomeTotal),
            valueColor = MaterialTheme.moneyColors.income,
            modifier = Modifier.weight(1f),
        )
        TotalColumn(
            label = "Остаток",
            value = balanceText,
            valueColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TotalColumn(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun WeekdayHeader() {
    Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp)) {
        WEEKDAY_LETTERS.forEach { letter ->
            Text(
                text = letter,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * A ruled table: the divider color shows through the one-pixel gaps between the cells, so every
 * day is boxed without any cell drawing its own border.
 */
@Composable
private fun CalendarGrid(
    month: YearMonth,
    days: List<CalendarDay>,
    today: LocalDate,
    onDayClick: (LocalDate) -> Unit,
) {
    if (days.isEmpty()) return
    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.outlineVariant)
            .padding(1.dp),
    ) {
        days.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    val adjacent = YearMonth.from(day.date) != month
                    DayCell(
                        day = day,
                        adjacent = adjacent,
                        today = today,
                        onClick = { onDayClick(day.date) },
                        modifier = Modifier
                            .weight(1f)
                            .height(CELL_HEIGHT)
                            .padding(end = 1.dp, bottom = 1.dp)
                            .background(MaterialTheme.colorScheme.surface),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: CalendarDay,
    adjacent: Boolean,
    today: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasRecords = day.expense.baseMinor > 0 || day.income.baseMinor > 0
    // Days of the visible month are dimmed once they lie ahead; borrowed days always are.
    val isFuture = day.date.isAfter(today)
    val dimmed = adjacent || isFuture
    Box(
        modifier = if (hasRecords) modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick) else modifier,
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 4.dp)) {
            DayNumber(day = day.date, today = today, dimmed = dimmed)
            Spacer(modifier = Modifier.weight(1f))
            if (hasRecords) {
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
                    if (day.expense.baseMinor > 0) {
                        Amount(
                            text = "−" + formatCellAmount(day.expense.baseMinor),
                            color = amountColor(MaterialTheme.moneyColors.expense, dimmed),
                        )
                    }
                    if (day.income.baseMinor > 0) {
                        Amount(
                            text = "+" + formatCellAmount(day.income.baseMinor),
                            color = amountColor(MaterialTheme.moneyColors.income, dimmed),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Amount(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        color = color,
    )
}

/** Future amounts stay recognizable but recessive, like the days themselves. */
@Composable
private fun amountColor(color: Color, dimmed: Boolean): Color =
    if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else color

@Composable
private fun DayNumber(day: LocalDate, today: LocalDate, dimmed: Boolean) {
    val style = MaterialTheme.typography.labelSmall
    val color = if (dimmed) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    if (day == today) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = day.dayOfMonth.toString(),
                style = style,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    } else {
        Text(
            text = day.dayOfMonth.toString(),
            style = style,
            fontWeight = FontWeight.Medium,
            color = color,
            modifier = Modifier.height(22.dp),
        )
    }
}

/**
 * The glance format for a cell: kopecks rounded away and the currency left out — a cell shows the
 * shape of the month, the exact sums stay in the journal and the statistics.
 */
private fun formatCellAmount(minor: Long): String {
    val rubles = (minor + KOPECKS_PER_RUBLE / 2) / KOPECKS_PER_RUBLE
    return formatAmount(rubles * KOPECKS_PER_RUBLE, withCurrency = false)
}
