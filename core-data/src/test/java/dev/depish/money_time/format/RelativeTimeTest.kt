package dev.depish.money_time.format

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeTimeTest {

    private val zone = ZoneOffset.UTC
    private val now = at(2026, 11, 21, 15, 0)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).toInstant(zone).toEpochMilli()

    private fun relative(millis: Long) = formatRelativeTime(millis, nowMillis = now, zone = zone)

    @Test
    fun `recent records count minutes`() {
        assertEquals("только что", relative(now - 20_000))
        // The other device's clock may be slightly ahead.
        assertEquals("только что", relative(now + 30_000))
        assertEquals("5 мин назад", relative(at(2026, 11, 21, 14, 55)))
    }

    @Test
    fun `older records show the time, then the day`() {
        assertEquals("09:30", relative(at(2026, 11, 21, 9, 30)))
        assertEquals("вчера, 23:10", relative(at(2026, 11, 20, 23, 10)))
        assertEquals("17 сент.", relative(at(2026, 9, 17, 12, 0)))
        assertEquals("1 мая", relative(at(2026, 5, 1, 12, 0)))
        assertEquals("17.09.2025", relative(at(2025, 9, 17, 12, 0)))
    }

    @Test
    fun `a few minutes past midnight is still yesterday`() {
        val justAfterMidnight = at(2026, 11, 22, 0, 5)
        assertEquals(
            "вчера, 23:58",
            formatRelativeTime(at(2026, 11, 21, 23, 58), nowMillis = justAfterMidnight, zone = zone),
        )
    }
}
