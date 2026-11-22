package dev.depish.money_time.stats

import dev.depish.money_time.rates.CurrencyConverter
import dev.depish.money_time.rates.ExchangeRateEntity
import dev.depish.money_time.search.JournalPeriod
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsSummaryTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 22) // a Sunday

    private fun day(month: Int, day: Int, year: Int = 2026) = LocalDate.of(year, month, day)
    private fun range(from: LocalDate, to: LocalDate) = JournalPeriod(from, to)

    @Test
    fun `periods step back and forth`() {
        val week = StatsPeriod.current(StatsScale.WEEK, today)
        assertEquals(range(day(11, 16), day(11, 22)), week.range)
        assertEquals(range(day(11, 9), day(11, 15)), week.shifted(-1).range)
        assertFalse(week.hasNext(today))
        assertTrue(week.shifted(-1).hasNext(today))

        val november = StatsPeriod.current(StatsScale.MONTH, today)
        assertEquals(StatsPeriod.month(YearMonth.of(2026, 10)), november.shifted(-1))
        assertEquals(StatsPeriod.year(2025), StatsPeriod.current(StatsScale.YEAR, today).shifted(-1))

        // A custom range moves by its own length.
        val tenDays = StatsPeriod.custom(day(11, 1), day(11, 10))
        assertEquals(range(day(11, 11), day(11, 20)), tenDays.shifted(1).range)
    }

    @Test
    fun `a running period is compared with the same days of the previous one`() {
        val november = StatsPeriod.month(YearMonth.of(2026, 11))
        assertEquals(range(day(10, 1), day(10, 22)), november.comparison(today))
        // A finished period is compared with the whole previous one.
        assertEquals(range(day(9, 1), day(9, 30)), november.shifted(-1).comparison(today))
        // 30 days into March is more than February has.
        val march = StatsPeriod.month(YearMonth.of(2026, 3))
        assertEquals(range(day(2, 1), day(2, 28)), march.comparison(day(3, 30)))
    }

    @Test
    fun `chart bars are days or months`() {
        assertEquals(7, StatsPeriod.current(StatsScale.WEEK, today).buckets().size)
        assertEquals(30, StatsPeriod.month(YearMonth.of(2026, 11)).buckets().size)
        assertEquals(12, StatsPeriod.year(2026).buckets().size)
        assertEquals(BucketUnit.DAY, StatsPeriod.custom(day(10, 1), day(11, 30)).bucketUnit)
        // Long custom ranges get months, the first and last clipped to the range.
        val long = StatsPeriod.custom(day(8, 15), day(11, 10))
        val bars = long.buckets()
        assertEquals(BucketUnit.MONTH, long.bucketUnit)
        assertEquals(range(day(8, 15), day(8, 31)), bars.first())
        assertEquals(range(day(11, 1), day(11, 10)), bars.last())
    }

    private val converter = CurrencyConverter(
        listOf(ExchangeRateEntity("USD", 1, "3", date = "2026-11-20", fetchedAt = 0)),
    )

    private fun entry(date: LocalDate, amountMinor: Long, category: String = "food", currency: String = "BYN") =
        StatEntry(date.atTime(12, 0).toInstant(zone).toEpochMilli(), category, currency, amountMinor)

    @Test
    fun `totals, categories, bars and the comparison`() {
        val entries = listOf(
            entry(day(11, 2), 1_000),
            entry(day(11, 2), 500, category = "cafe"),
            entry(day(11, 20), 1_000, category = "cafe", currency = "USD"), // 30 руб.
            entry(day(10, 5), 2_000), // in the comparison range
            entry(day(10, 25), 9_000), // after 22 October: outside it
        )
        val summary = summarize(entries, StatsPeriod.month(YearMonth.of(2026, 11)), converter, today, zone)

        assertEquals(4_500L, summary.total.baseMinor)
        assertTrue(summary.total.approximate)
        assertEquals(listOf("cafe", "food"), summary.categories.map { it.categoryId })
        assertEquals(2, summary.categories.first().count)
        assertEquals(30, summary.bars.size)
        assertEquals(1_500L, summary.bars[1].total.baseMinor)
        assertEquals(0L, summary.bars[2].total.baseMinor)
        assertEquals(2_000L, summary.comparisonTotal.baseMinor)
        assertEquals(125, summary.changePercent)
        // 22 days have passed.
        assertEquals(4_500L / 22, summary.average?.baseMinor)
        // A year averages per month: eleven of them have begun by 22 November.
        val year = summarize(entries, StatsPeriod.year(2026), converter, today, zone)
        assertEquals((4_500L + 11_000L) / 11, year.average?.baseMinor)
    }

    @Test
    fun `no percentage from zero, no average for the future`() {
        val summary = summarize(
            listOf(entry(day(11, 2), 1_000)),
            StatsPeriod.month(YearMonth.of(2026, 11)),
            converter,
            today,
            zone,
        )
        assertNull(summary.changePercent)
        val future = summarize(emptyList(), StatsPeriod.month(YearMonth.of(2026, 12)), converter, today, zone)
        assertNull(future.average)
    }
}
