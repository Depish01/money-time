package dev.depish.money_time.format

import android.text.format.DateUtils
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

fun formatRelativeTime(timestampMillis: Long): String =
    DateUtils.getRelativeTimeSpanString(
        timestampMillis,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()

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
