package dev.depish.money_time.recurring

import dev.depish.money_time.backup.BackupContents
import dev.depish.money_time.backup.BackupFormat
import dev.depish.money_time.format.formatDueDate
import dev.depish.money_time.format.formatRepeat
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurringPaymentTest {

    private fun payment(start: LocalDate, unit: RepeatUnit = RepeatUnit.MONTH, nextIndex: Int = 0) =
        RecurringPaymentEntity(
            id = "rent",
            title = "Аренда",
            amountMinor = 50_000,
            type = "expense",
            categoryId = "home",
            accountId = "card",
            repeat = unit.storageValue,
            startEpochDay = start.toEpochDay(),
            nextIndex = nextIndex,
            updatedAt = 1,
        )

    @Test
    fun `the 31st falls on the last day of short months and comes back`() {
        val rent = payment(LocalDate.of(2026, 1, 31))
        assertEquals(LocalDate.of(2026, 2, 28), rent.occurrence(1))
        assertEquals(LocalDate.of(2026, 3, 31), rent.occurrence(2))
        assertEquals(LocalDate.of(2026, 4, 30), rent.occurrence(3))
    }

    @Test
    fun `weeks and years`() {
        val weekly = payment(LocalDate.of(2026, 11, 18), RepeatUnit.WEEK)
        assertEquals(LocalDate.of(2026, 12, 2), weekly.occurrence(2))
        val leap = payment(LocalDate.of(2028, 2, 29), RepeatUnit.YEAR)
        assertEquals(LocalDate.of(2029, 2, 28), leap.occurrence(1))
        assertEquals(LocalDate.of(2032, 2, 29), leap.occurrence(4))
    }

    @Test
    fun `due once the next occurrence is today or past`() {
        val rent = payment(LocalDate.of(2026, 10, 5), nextIndex = 1)
        assertEquals(LocalDate.of(2026, 11, 5), rent.nextDue)
        assertFalse(rent.isDue(LocalDate.of(2026, 11, 4)))
        assertTrue(rent.isDue(LocalDate.of(2026, 11, 5)))
        assertTrue(rent.isDue(LocalDate.of(2026, 11, 22)))
    }

    @Test
    fun `rescheduling restarts from the new date, keeping state when the date stays`() {
        val rent = payment(LocalDate.of(2026, 10, 5), nextIndex = 1).copy(notifiedIndex = 1)
        assertSame(rent, rent.rescheduled(LocalDate.of(2026, 11, 5)))
        val moved = rent.rescheduled(LocalDate.of(2026, 11, 10))
        assertEquals(LocalDate.of(2026, 11, 10), moved.nextDue)
        assertEquals(0, moved.nextIndex)
        assertEquals(-1, moved.notifiedIndex)
        assertEquals(LocalDate.of(2026, 12, 10), moved.occurrence(1))
    }

    @Test
    fun labels() {
        assertEquals("Каждый месяц, 5-го", formatRepeat(RepeatUnit.MONTH, LocalDate.of(2026, 11, 5)))
        assertEquals("Каждую неделю, по средам", formatRepeat(RepeatUnit.WEEK, LocalDate.of(2026, 11, 18)))
        assertEquals("Каждый год, 5 марта", formatRepeat(RepeatUnit.YEAR, LocalDate.of(2027, 3, 5)))
        val today = LocalDate.of(2026, 11, 22)
        assertEquals("сегодня", formatDueDate(today, today))
        assertEquals("завтра", formatDueDate(today.plusDays(1), today))
        assertEquals("5 декабря", formatDueDate(LocalDate.of(2026, 12, 5), today))
        assertEquals("5 января 2027", formatDueDate(LocalDate.of(2027, 1, 5), today))
    }

    @Test
    fun `templates survive a backup round trip`() {
        val rent = payment(LocalDate.of(2026, 10, 5), nextIndex = 1).copy(deleted = true)
        // A utility bill: no fixed amount.
        val bills = payment(LocalDate.of(2026, 11, 15)).copy(id = "bills", amountMinor = 0)
        assertTrue(rent.hasFixedAmount)
        assertFalse(bills.hasFixedAmount)
        val decoded = BackupFormat.decode(
            BackupFormat.encode(BackupContents(0, emptyList(), emptyList(), emptyList(), listOf(rent, bills))),
        )
        assertEquals(listOf(rent, bills), decoded.recurring)
    }
}
