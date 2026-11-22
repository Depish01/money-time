package dev.depish.money_time.search

import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.format.formatPeriod
import dev.depish.money_time.format.formatRecordCount
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalFilterTest {

    private val zone = ZoneOffset.UTC

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 12) =
        LocalDateTime.of(year, month, day, hour, 0).toInstant(zone).toEpochMilli()

    private val coffee = TransactionEntity(
        id = "coffee", amountMinor = 1_240, type = "expense", categoryId = "cafe",
        accountId = "card", timestamp = millis(2026, 11, 17), note = "Капучино с Ёжиком",
    )
    private val transfer = TransactionEntity(
        id = "transfer", amountMinor = 30_000, type = "transfer", categoryId = null,
        accountId = "card", toAccountId = "usd", toAmountMinor = 9_900, timestamp = millis(2026, 10, 1),
    )

    private fun JournalFilter.matchesCoffee() = matches(coffee, "Кафе", "Карта", null, zone)
    private fun JournalFilter.matchesTransfer() = matches(transfer, null, "Карта", "Доллары", zone)

    @Test
    fun `an empty filter lets everything through`() {
        assertFalse(JournalFilter().isActive)
        assertTrue(JournalFilter().matchesCoffee())
        assertTrue(JournalFilter(query = "  ").matchesTransfer())
    }

    @Test
    fun `text is found in the note, category and account names, ignoring case and ё`() {
        assertTrue(JournalFilter(query = "капучино").matchesCoffee())
        assertTrue(JournalFilter(query = "ежик").matchesCoffee())
        assertTrue(JournalFilter(query = "КАФЕ").matchesCoffee())
        assertTrue(JournalFilter(query = "кафе карта").matchesCoffee())
        // Every word has to match somewhere.
        assertFalse(JournalFilter(query = "кафе наличные").matchesCoffee())
        assertTrue(JournalFilter(query = "доллары").matchesTransfer())
        assertTrue(JournalFilter(query = "перевод").matchesTransfer())
        assertFalse(JournalFilter(query = "перевод").matchesCoffee())
    }

    @Test
    fun `amounts are found whole or to the kopeck`() {
        assertTrue(JournalFilter(query = "12").matchesCoffee())
        assertTrue(JournalFilter(query = "12,40").matchesCoffee())
        assertFalse(JournalFilter(query = "12,50").matchesCoffee())
        assertFalse(JournalFilter(query = "13").matchesCoffee())
        // Either side of a transfer; an amount combines with words like any other word.
        assertTrue(JournalFilter(query = "99").matchesTransfer())
        assertTrue(JournalFilter(query = "300 карта").matchesTransfer())
        assertFalse(JournalFilter(query = "300 наличные").matchesTransfer())
        // A group separator does not split an amount in two.
        assertTrue(JournalFilter(query = "1 240").matches(coffee.copy(amountMinor = 124_000), "Кафе", "Карта", null, zone))
    }

    @Test
    fun `type, category, account and period narrow down`() {
        assertTrue(JournalFilter(type = "expense", categoryId = "cafe").matchesCoffee())
        assertFalse(JournalFilter(type = "income").matchesCoffee())
        assertFalse(JournalFilter(categoryId = "food").matchesCoffee())
        // A transfer belongs to both of its accounts.
        assertTrue(JournalFilter(accountId = "usd").matchesTransfer())
        assertTrue(JournalFilter(accountId = "card").matchesTransfer())
        assertFalse(JournalFilter(accountId = "usd").matchesCoffee())

        val november = JournalPeriod.month(YearMonth.of(2026, 11))
        assertTrue(JournalFilter(period = november).matchesCoffee())
        assertFalse(JournalFilter(period = november).matchesTransfer())
        // Both ends of a period are whole days.
        val lastDay = JournalPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 17))
        assertTrue(lastDay.contains(millis(2026, 11, 17, hour = 23), zone))
        assertFalse(lastDay.contains(millis(2026, 11, 18, hour = 0), zone))
    }

    @Test
    fun `period labels`() {
        val today = LocalDate.of(2026, 11, 21)
        assertEquals("Ноябрь 2026", formatPeriod(JournalPeriod.month(YearMonth.of(2026, 11)), today))
        assertEquals("2026 год", formatPeriod(JournalPeriod.year(2026), today))
        assertEquals(
            "1 сент. – 17 нояб.",
            formatPeriod(JournalPeriod(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 17)), today),
        )
        assertEquals("17 нояб.", formatPeriod(JournalPeriod(today.minusDays(4), today.minusDays(4)), today))
        assertEquals("17–20 нояб.", formatPeriod(JournalPeriod(today.minusDays(4), today.minusDays(1)), today))
        assertEquals(
            "01.12.2025 – 17.01.2026",
            formatPeriod(JournalPeriod(LocalDate.of(2025, 12, 1), LocalDate.of(2026, 1, 17)), today),
        )
    }

    @Test
    fun `record count agrees with the number`() {
        assertEquals("1 запись", formatRecordCount(1))
        assertEquals("3 записи", formatRecordCount(3))
        assertEquals("5 записей", formatRecordCount(5))
        assertEquals("11 записей", formatRecordCount(11))
        assertEquals("21 запись", formatRecordCount(21))
        assertEquals("112 записей", formatRecordCount(112))
    }
}
