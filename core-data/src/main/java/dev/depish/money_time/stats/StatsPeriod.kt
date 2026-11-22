package dev.depish.money_time.stats

import dev.depish.money_time.search.JournalPeriod
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** How the statistics period is chosen and stepped through. */
enum class StatsScale { WEEK, MONTH, YEAR, CUSTOM }

/** What one bar of the dynamics chart covers. */
enum class BucketUnit { DAY, MONTH }

/**
 * The period the statistics show. [range] is whole days, both ends included, like the journal
 * filter, so a period carries over to the journal unchanged.
 */
data class StatsPeriod(val scale: StatsScale, val range: JournalPeriod) {

    val lengthDays: Long get() = ChronoUnit.DAYS.between(range.start, range.endInclusive) + 1

    /**
     * The next ([steps] 1) or previous (-1) period of the same kind. A custom range moves by its
     * own length, so "1–10" is followed by "11–20".
     */
    fun shifted(steps: Int): StatsPeriod = when (scale) {
        StatsScale.WEEK -> week(range.start.plusWeeks(steps.toLong()))
        StatsScale.MONTH -> month(YearMonth.from(range.start).plusMonths(steps.toLong()))
        StatsScale.YEAR -> year(range.start.year + steps)
        StatsScale.CUSTOM -> {
            val days = lengthDays * steps
            custom(range.start.plusDays(days), range.endInclusive.plusDays(days))
        }
    }

    /** Nothing has been booked in the future, so stepping forward stops at the period with today. */
    fun hasNext(today: LocalDate): Boolean = !shifted(1).range.start.isAfter(today)

    fun isInProgress(today: LocalDate): Boolean =
        !today.isBefore(range.start) && !today.isAfter(range.endInclusive)

    /**
     * What this period is compared with. A running period is compared with the same number of
     * days at the start of the previous one: 1–22 November against 1–22 October, not against the
     * whole of October, which would always look like a big drop.
     */
    fun comparison(today: LocalDate): JournalPeriod {
        val previous = shifted(-1).range
        if (!isInProgress(today)) return previous
        val elapsedDays = ChronoUnit.DAYS.between(range.start, today)
        val end = previous.start.plusDays(elapsedDays)
        // February is shorter than the 30 days of a running March, and so on.
        return JournalPeriod(previous.start, minOf(end, previous.endInclusive))
    }

    /** Days for a week or a month, months for a year; a custom range up to two months gets days. */
    val bucketUnit: BucketUnit
        get() = when (scale) {
            StatsScale.WEEK, StatsScale.MONTH -> BucketUnit.DAY
            StatsScale.YEAR -> BucketUnit.MONTH
            StatsScale.CUSTOM -> if (lengthDays <= MAX_DAILY_BARS) BucketUnit.DAY else BucketUnit.MONTH
        }

    /** The chart's bars, in order. Month bars of a custom range are clipped to the range. */
    fun buckets(): List<JournalPeriod> = when (bucketUnit) {
        BucketUnit.DAY -> generateSequence(range.start) { it.plusDays(1) }
            .takeWhile { !it.isAfter(range.endInclusive) }
            .map { JournalPeriod(it, it) }
            .toList()
        BucketUnit.MONTH -> generateSequence(YearMonth.from(range.start)) { it.plusMonths(1) }
            .takeWhile { !it.isAfter(YearMonth.from(range.endInclusive)) }
            .map { month ->
                JournalPeriod(
                    maxOf(month.atDay(1), range.start),
                    minOf(month.atEndOfMonth(), range.endInclusive),
                )
            }
            .toList()
    }

    companion object {
        private const val MAX_DAILY_BARS = 62

        /** Weeks start on Monday, as calendars do here. */
        fun week(containing: LocalDate): StatsPeriod {
            val monday = containing.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            return StatsPeriod(StatsScale.WEEK, JournalPeriod(monday, monday.plusDays(6)))
        }

        fun month(month: YearMonth) = StatsPeriod(StatsScale.MONTH, JournalPeriod.month(month))

        fun year(year: Int) = StatsPeriod(StatsScale.YEAR, JournalPeriod.year(year))

        fun custom(start: LocalDate, endInclusive: LocalDate) =
            StatsPeriod(StatsScale.CUSTOM, JournalPeriod(start, endInclusive))

        /** The period of [scale] that contains [today]; a custom one starts as the last 30 days. */
        fun current(scale: StatsScale, today: LocalDate): StatsPeriod = when (scale) {
            StatsScale.WEEK -> week(today)
            StatsScale.MONTH -> month(YearMonth.from(today))
            StatsScale.YEAR -> year(today.year)
            StatsScale.CUSTOM -> custom(today.minusDays(29), today)
        }
    }
}
