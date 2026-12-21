package dev.depish.money_time.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountCalculatorTest {
    @Test
    fun `adds decimal amounts and applies operator precedence`() {
        assertEquals(2_335L, calculateAmountMinor("12,40+7,85+3,10"))
        assertEquals(1_100L, calculateAmountMinor("1+2×5"))
        assertEquals(300L, calculateAmountMinor("6−8÷2+1"))
        assertEquals(200L, calculateAmountMinor("12÷3÷2"))
    }

    @Test
    fun `rounds once to minor units including exact halves after division`() {
        assertEquals(1L, calculateAmountMinor("1÷3×0,01×2"))
        assertEquals(1L, calculateAmountMinor("1÷6×0,03"))
        assertEquals(100L, calculateAmountMinor("1÷3×3"))
    }

    @Test
    fun `rejects invalid expressions and amounts outside the field bounds`() {
        listOf("", "12+", "1++2", "1÷0", "1−3", "1−1", "1÷1000", "9999999999+1", "1,234")
            .forEach { assertNull(it, calculateAmountMinor(it)) }
        assertEquals(999_999_999_999L, calculateAmountMinor("9999999999,99"))
    }
}
