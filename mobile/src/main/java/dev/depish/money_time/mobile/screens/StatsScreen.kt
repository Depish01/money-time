package dev.depish.money_time.mobile.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.formatBarLabel
import dev.depish.money_time.format.formatBarTitle
import dev.depish.money_time.format.formatPeriod
import dev.depish.money_time.format.formatTotal
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.mobile.components.PeriodPickerDialog
import dev.depish.money_time.mobile.components.StatsBarChart
import dev.depish.money_time.mobile.theme.moneyColors
import dev.depish.money_time.mobile.viewmodel.CategoryStat
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import dev.depish.money_time.mobile.viewmodel.StatsUi
import dev.depish.money_time.stats.BucketUnit
import dev.depish.money_time.stats.StatsBar
import dev.depish.money_time.stats.StatsPeriod
import dev.depish.money_time.stats.StatsScale
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

private val EXPENSE = TransactionType.EXPENSE.storageValue
private val INCOME = TransactionType.INCOME.storageValue

@Composable
fun StatsScreen(
    viewModel: MobileFinanceViewModel,
    /** Called after the journal filter is set to the records behind a row or a bar. */
    onShowInJournal: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val period = stats.period
    val type = stats.type
    var pickingDates by remember { mutableStateOf(false) }

    // One measure across categories and days, so every bar carries the same hue.
    val barColor =
        if (type == EXPENSE) MaterialTheme.moneyColors.expense else MaterialTheme.moneyColors.income

    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "scale") {
            ScaleSelector(
                scale = period.scale,
                onSelect = { scale ->
                    if (scale == StatsScale.CUSTOM) pickingDates = true else viewModel.showStatsScale(scale)
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item(key = "period") {
            PeriodNavigator(
                period = period,
                onPrevious = { viewModel.showStatsPeriod(period.shifted(-1)) },
                onNext = { viewModel.showStatsPeriod(period.shifted(1)) },
                onPickDates = { pickingDates = true },
            )
        }
        item(key = "type") {
            TypeSelector(
                type = type,
                onSelect = viewModel::showStatsType,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item(key = "total") { TotalBlock(stats) }

        val hasRecords = stats.summary.total.baseMinor > 0 || !stats.summary.total.isComplete
        if (stats.loaded && !hasRecords) {
            item(key = "empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "За этот период записей нет",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (hasRecords) {
            item(key = "chart") {
                DynamicsChart(
                    stats = stats,
                    color = barColor,
                    onShowBar = { bar ->
                        viewModel.showInJournal(type, bar.range)
                        onShowInJournal()
                    },
                )
            }
            item(key = "categories-title") {
                Text(
                    text = "По категориям",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
                )
            }
        }

        items(stats.rows, key = { it.categoryId ?: "none" }) { row ->
            CategoryStatRow(
                row = row,
                barColor = barColor,
                onClick = {
                    viewModel.showInJournal(type, period.range, row.categoryId)
                    onShowInJournal()
                },
            )
        }
    }

    if (pickingDates) {
        PeriodPickerDialog(
            initial = period.range.takeIf { period.scale == StatsScale.CUSTOM },
            onPicked = { range -> viewModel.showStatsPeriod(StatsPeriod.custom(range.start, range.endInclusive)) },
            onDismiss = { pickingDates = false },
        )
    }
}

@Composable
private fun ScaleSelector(scale: StatsScale, onSelect: (StatsScale) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(
        StatsScale.WEEK to "Неделя",
        StatsScale.MONTH to "Месяц",
        StatsScale.YEAR to "Год",
        StatsScale.CUSTOM to "Даты",
    )
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = scale == value,
                // "Даты" opens the picker again even while selected, to change the range.
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                icon = {},
            ) {
                Text(label, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PeriodNavigator(
    period: StatsPeriod,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPickDates: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Предыдущий период")
        }
        Text(
            text = formatPeriod(period.range),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onPickDates)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        IconButton(onClick = onNext, enabled = period.hasNext(LocalDate.now())) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Следующий период")
        }
    }
}

@Composable
private fun TypeSelector(type: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(EXPENSE to "Расходы", INCOME to "Доходы")
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = type == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) {
                Text(label)
            }
        }
    }
}

/** The headline number, how it compares with the period before, and the daily average. */
@Composable
private fun TotalBlock(stats: StatsUi) {
    val summary = stats.summary
    val isExpense = stats.type == EXPENSE
    val span = when (stats.period.scale) {
        StatsScale.WEEK -> "за неделю"
        StatsScale.MONTH -> "за месяц"
        StatsScale.YEAR -> "за год"
        StatsScale.CUSTOM -> "за период"
    }
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
        Text(
            text = (if (isExpense) "Расходы " else "Доходы ") + span,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = formatTotal(summary.total),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // "1–22 окт.: 912 руб.  ▲ 15 %": the earlier figure in plain ink, the change beside it.
        if (summary.comparisonTotal.baseMinor > 0) {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${formatPeriod(summary.comparisonRange)}: ${formatTotal(summary.comparisonTotal)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                summary.changePercent?.let { change -> ChangeBadge(change, isExpense) }
            }
        }
        summary.average?.takeIf { it.baseMinor > 0 }?.let { average ->
            val per = if (stats.period.bucketUnit == BucketUnit.MONTH) "в месяц" else "в день"
            Text(
                text = "В среднем ${formatTotal(average)} $per",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        MissingRatesNote(summary.total.missingCurrencies, modifier = Modifier.padding(top = 4.dp))
    }
}

/**
 * "▲ 15 %" or "▼ 15 %". The arrow carries the direction, so the color is not the only signal: red
 * when it is bad news (spending up, income down), green when good.
 */
@Composable
private fun ChangeBadge(changePercent: Int, isExpense: Boolean) {
    val text: String
    val color: Color
    when {
        changePercent == 0 -> {
            text = "без изменений"
            color = MaterialTheme.colorScheme.onSurfaceVariant
        }
        else -> {
            val up = changePercent > 0
            text = (if (up) "▲ " else "▼ ") + "${abs(changePercent)} %"
            color = if (up == isExpense) MaterialTheme.moneyColors.expense else MaterialTheme.moneyColors.income
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier.padding(start = 12.dp),
    )
}

/** Bars per day or month. Tapping one shows its sum above the chart, with a way into the journal. */
@Composable
private fun DynamicsChart(stats: StatsUi, color: Color, onShowBar: (StatsBar) -> Unit) {
    val bars = stats.summary.bars
    // A new period or type starts with nothing selected.
    var selected by rememberSaveable(stats.period, stats.type) { mutableStateOf<Int?>(null) }
    val selectedBar = selected?.let(bars::getOrNull)

    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        Row(
            // A fixed height: the button appears with a selection, and the chart must not jump.
            modifier = Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectedBar != null) {
                Text(
                    text = "${formatBarTitle(selectedBar.range)}: ${formatTotal(selectedBar.total)}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (selectedBar.total.baseMinor > 0) {
                    TextButton(onClick = { onShowBar(selectedBar) }) { Text("Записи") }
                }
            } else {
                Text(
                    text = "Нажмите на столбец, чтобы увидеть сумму",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        StatsBarChart(
            values = bars.map { it.total.baseMinor },
            labels = barLabels(stats.period, bars),
            color = color,
            selectedIndex = selected,
            onSelect = { selected = it },
            description = "График по " + if (stats.period.bucketUnit == BucketUnit.DAY) "дням" else "месяцам",
        )
    }
}

/** Every label while they fit; past a dozen bars, only some, so they do not run into each other. */
private fun barLabels(period: StatsPeriod, bars: List<StatsBar>): List<String?> {
    val unit = period.bucketUnit
    val step = (bars.size + 6) / 7
    return bars.mapIndexed { index, bar ->
        val shown = when {
            bars.size <= 12 -> true
            // A calendar month reads best at round days: 1, 5, 10 … 30.
            period.scale == StatsScale.MONTH -> bar.range.start.dayOfMonth.let { it == 1 || it % 5 == 0 }
            else -> index % step == 0
        }
        if (shown) formatBarLabel(bar.range, unit, period.scale) else null
    }
}

@Composable
private fun CategoryStatRow(row: CategoryStat, barColor: Color, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = categoryIconFor(row.icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.size(12.dp))
            Text(
                text = row.name,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${(row.share * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            Text(
                text = formatTotal(row.total),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        ShareBar(
            share = row.share,
            color = barColor,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

/** Thin bar with rounded ends, anchored to the left edge; the track stays recessive. */
@Composable
private fun ShareBar(share: Float, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction = share.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(4.dp))
                .background(color),
        )
    }
}
