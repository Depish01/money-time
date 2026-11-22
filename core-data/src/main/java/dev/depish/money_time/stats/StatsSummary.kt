package dev.depish.money_time.stats

import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.rates.CurrencyAmount
import dev.depish.money_time.rates.CurrencyConverter
import dev.depish.money_time.search.JournalPeriod
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One expense or income as the statistics see it: already of the type being shown. */
data class StatEntry(
    val timestamp: Long,
    val categoryId: String?,
    /** The currency of [amountMinor], i.e. of the record's account. */
    val currency: String,
    val amountMinor: Long,
)

data class CategorySum(val categoryId: String?, val total: ConvertedTotal, val count: Int)

data class StatsBar(val range: JournalPeriod, val total: ConvertedTotal)

data class StatsSummary(
    val total: ConvertedTotal,
    /** Largest first. */
    val categories: List<CategorySum>,
    /** One per [StatsPeriod.buckets], zero ones included, so the chart has no gaps. */
    val bars: List<StatsBar>,
    val comparisonRange: JournalPeriod,
    val comparisonTotal: ConvertedTotal,
    /**
     * Per day, or per month where the bars are months, over the bars that have begun; null when
     * none have (a period entirely in the future).
     */
    val average: ConvertedTotal?,
) {
    /**
     * Change against [comparisonTotal] in whole percent, or null when there is nothing to compare
     * with: a rise from zero is not a percentage.
     */
    val changePercent: Int?
        get() {
            val before = comparisonTotal.baseMinor
            if (before <= 0L) return null
            return Math.round((total.baseMinor - before) * 100.0 / before).toInt()
        }
}

/**
 * Everything the statistics screen shows for [period]. [entries] may span any time: what falls
 * outside the period and its comparison is ignored. Amounts are converted at today's rates, as
 * every other total in the app.
 */
fun summarize(
    entries: List<StatEntry>,
    period: StatsPeriod,
    converter: CurrencyConverter,
    today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
): StatsSummary {
    val dated = entries.map { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() to it }
    fun inRange(range: JournalPeriod) =
        dated.filter { (date, _) -> !date.isBefore(range.start) && !date.isAfter(range.endInclusive) }
    fun total(rows: List<Pair<LocalDate, StatEntry>>) =
        converter.total(rows.map { (_, entry) -> CurrencyAmount(entry.currency, entry.amountMinor) })

    val current = inRange(period.range)
    val total = total(current)

    val categories = current
        .groupBy { (_, entry) -> entry.categoryId }
        .map { (categoryId, rows) -> CategorySum(categoryId, total(rows), rows.size) }
        .sortedByDescending { it.total.baseMinor }

    val buckets = period.buckets()
    val byBucket = current.groupBy { (date, _) ->
        // Buckets are in order and do not overlap, so a binary search finds the one with the date.
        buckets.binarySearch { bucket ->
            when {
                bucket.endInclusive.isBefore(date) -> -1
                bucket.start.isAfter(date) -> 1
                else -> 0
            }
        }
    }
    val bars = buckets.mapIndexed { index, range -> StatsBar(range, total(byBucket[index].orEmpty())) }

    val comparisonRange = period.comparison(today)
    val begunBars = buckets.count { !it.start.isAfter(today) }
    val average = if (begunBars == 0) null else total.copy(baseMinor = total.baseMinor / begunBars)

    return StatsSummary(
        total = total,
        categories = categories,
        bars = bars,
        comparisonRange = comparisonRange,
        comparisonTotal = total(inRange(comparisonRange)),
        average = average,
    )
}
