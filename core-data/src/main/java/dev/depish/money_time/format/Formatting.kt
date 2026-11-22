package dev.depish.money_time.format

import dev.depish.money_time.recurring.RepeatUnit
import dev.depish.money_time.search.JournalPeriod
import dev.depish.money_time.stats.BucketUnit
import dev.depish.money_time.stats.StatsScale
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Every label in both apps is written in Russian, so dates and amounts follow it instead of the
 * device locale — otherwise a phone set to English shows "Сегодня" next to "20 Sep".
 */
private val UI_LOCALE: Locale = Locale.forLanguageTag("ru")

/**
 * Short "when" for the watch journal: "только что", "5 мин назад", "14:30", "вчера, 14:30",
 * "17 сент.", "17.09.2025". Written out rather than taken from DateUtils, which follows the device
 * locale and printed "September 17" on an English-language watch next to Russian labels.
 */
fun formatRelativeTime(
    timestampMillis: Long,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val elapsedMinutes = (nowMillis - timestampMillis) / 60_000
    val moment = Instant.ofEpochMilli(timestampMillis).atZone(zone)
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val date = moment.toLocalDate()
    return when {
        // A record from a few seconds in the future (clocks of phone and watch differ) is "now" too.
        elapsedMinutes < 1 -> "только что"
        elapsedMinutes < 60 && date == today -> "$elapsedMinutes мин назад"
        date == today -> time.format(moment)
        date == today.minusDays(1) -> "вчера, ${time.format(moment)}"
        date.year == today.year -> "${date.dayOfMonth} ${SHORT_MONTHS[date.monthValue - 1]}"
        else -> numericDate.format(date)
    }
}

/** Genitive and short, as after a day number; fixed here so the JVM and Android agree. */
private val SHORT_MONTHS = listOf(
    "янв.", "февр.", "марта", "апр.", "мая", "июня", "июля", "авг.", "сент.", "окт.", "нояб.", "дек.",
)

/** Header above a day's transactions: "Сегодня", "Вчера", "12 сентября", "12 сентября 2025". */
fun formatDayLabel(timestampMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        date == today -> "Сегодня"
        date == today.minusDays(1) -> "Вчера"
        date.year == today.year -> dayMonth.format(date)
        else -> dayMonthYear.format(date)
    }
}

/** Title of the statistics month picker: "Сентябрь 2026". */
fun formatMonthTitle(month: YearMonth): String =
    monthYear.format(month.atDay(1)).replaceFirstChar { it.titlecase(UI_LOCALE) }

/**
 * The journal's period filter: "Ноябрь 2026", "2026 год", "17 сент.", "17–20 нояб.", "1 сент. – 17 нояб.",
 * "01.12.2025 – 17.01.2026". Days get their year only when it is not the current one.
 */
fun formatPeriod(period: JournalPeriod, today: LocalDate = LocalDate.now()): String {
    period.wholeMonth?.let { return formatMonthTitle(it) }
    period.wholeYear?.let { return "$it год" }
    val thisYear = period.start.year == today.year && period.endInclusive.year == today.year
    fun day(date: LocalDate) =
        if (thisYear) "${date.dayOfMonth} ${SHORT_MONTHS[date.monthValue - 1]}" else numericDate.format(date)
    val sameMonth = thisYear && period.start.month == period.endInclusive.month
    return when {
        period.start == period.endInclusive -> day(period.start)
        // "17–20 нояб.": the month once is enough.
        sameMonth -> "${period.start.dayOfMonth}–${day(period.endInclusive)}"
        else -> "${day(period.start)} – ${day(period.endInclusive)}"
    }
}

/** Under a chart bar: "пн" for a week, "17" for a month, "ноя" for a year. */
fun formatBarLabel(bar: JournalPeriod, unit: BucketUnit, scale: StatsScale): String = when {
    unit == BucketUnit.MONTH -> AXIS_MONTHS[bar.start.monthValue - 1]
    scale == StatsScale.WEEK -> WEEKDAYS[bar.start.dayOfWeek.value - 1]
    else -> bar.start.dayOfMonth.toString()
}

/** Above the chart for the tapped bar: "пн, 17 нояб.", or the month: "Ноябрь 2026". */
fun formatBarTitle(bar: JournalPeriod, today: LocalDate = LocalDate.now()): String =
    if (bar.start == bar.endInclusive) {
        "${WEEKDAYS[bar.start.dayOfWeek.value - 1]}, ${formatPeriod(bar, today)}"
    } else {
        formatPeriod(bar, today)
    }

private val WEEKDAYS = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")

/** Nominative and three letters, short enough to fit twelve under a phone-wide chart. */
private val AXIS_MONTHS = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")

/** "1 запись", "3 записи", "11 записей", "21 запись". */
fun formatRecordCount(count: Int): String {
    val lastTwo = count % 100
    val word = when {
        lastTwo in 11..14 -> "записей"
        count % 10 == 1 -> "запись"
        count % 10 in 2..4 -> "записи"
        else -> "записей"
    }
    return "$count $word"
}

/** Date button in the editor: "12 сент. 2026, 14:30". */
fun formatDateTime(timestampMillis: Long): String =
    dateTime.format(Instant.ofEpochMilli(timestampMillis).atZone(ZoneId.systemDefault()))

fun formatTime(timestampMillis: Long): String =
    time.format(Instant.ofEpochMilli(timestampMillis).atZone(ZoneId.systemDefault()))

private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", UI_LOCALE)
private val dayMonthYear = DateTimeFormatter.ofPattern("d MMMM yyyy", UI_LOCALE)
private val monthYear = DateTimeFormatter.ofPattern("LLLL yyyy", UI_LOCALE)
private val dateTime = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", UI_LOCALE)
private val time = DateTimeFormatter.ofPattern("HH:mm", UI_LOCALE)
private val numericDate = DateTimeFormatter.ofPattern("dd.MM.yyyy", UI_LOCALE)

// --- recurring payments ---

/** Locative plural, for "по понедельникам". */
private val WEEKDAYS_PLURAL = listOf(
    "понедельникам", "вторникам", "средам", "четвергам", "пятницам", "субботам", "воскресеньям",
)

/** "Каждый месяц, 5-го", "Каждую неделю, по средам", "Каждый год, 5 марта". */
fun formatRepeat(unit: RepeatUnit, start: LocalDate): String = when (unit) {
    RepeatUnit.WEEK -> "Каждую неделю, по ${WEEKDAYS_PLURAL[start.dayOfWeek.value - 1]}"
    RepeatUnit.MONTH -> "Каждый месяц, ${start.dayOfMonth}-го"
    RepeatUnit.YEAR -> "Каждый год, ${start.format(dayMonth)}"
}

/** When a recurring payment is next due: "сегодня", "завтра", "вчера", "5 декабря", "5 декабря 2027". */
fun formatDueDate(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> "сегодня"
    today.plusDays(1) -> "завтра"
    today.minusDays(1) -> "вчера"
    else -> date.format(if (date.year == today.year) dayMonth else dayMonthYear)
}
