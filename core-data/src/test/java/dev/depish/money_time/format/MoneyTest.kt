package dev.depish.money_time.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {

    private val nbsp = ' '

    @Test
    fun `formats whole rubles with grouped thousands`() {
        assertEquals("0$nbsp$CURRENCY_LABEL", formatAmount(0))
        assertEquals("999$nbsp$CURRENCY_LABEL", formatAmount(99_900))
        assertEquals("1${nbsp}234$nbsp$CURRENCY_LABEL", formatAmount(123_400))
        assertEquals("12${nbsp}500$nbsp$CURRENCY_LABEL", formatAmount(1_250_000))
        assertEquals("1${nbsp}000${nbsp}000$nbsp$CURRENCY_LABEL", formatAmount(100_000_000))
    }

    @Test
    fun `shows kopecks only when there are any`() {
        assertEquals("1${nbsp}234,50$nbsp$CURRENCY_LABEL", formatAmount(123_450))
        assertEquals("0,05$nbsp$CURRENCY_LABEL", formatAmount(5))
    }

    @Test
    fun `negative amounts get a minus sign and bare numbers drop the currency`() {
        assertEquals("−300$nbsp$CURRENCY_LABEL", formatAmount(-30_000))
        assertEquals("1${nbsp}234,50", formatAmount(123_450, withCurrency = false))
    }

    @Test
    fun `input text round-trips through the parser`() {
        assertEquals("1234,50", formatAmountInput(123_450))
        assertEquals("1234", formatAmountInput(123_400))
        assertEquals(123_450L, parseAmountMinor(formatAmountInput(123_450)))
    }

    @Test
    fun `parses common ways of typing an amount`() {
        assertEquals(1_234_00L, parseAmountMinor("1234"))
        assertEquals(1_234_50L, parseAmountMinor("1234,5"))
        assertEquals(1_234_50L, parseAmountMinor("1234.50"))
        assertEquals(1_234_50L, parseAmountMinor("1 234,50"))
        assertEquals(1_200L, parseAmountMinor("12."))
        assertEquals(50L, parseAmountMinor(",5"))
        assertEquals(1_999L, parseAmountMinor("19.99"))
        assertEquals(0L, parseAmountMinor("0"))
    }

    @Test
    fun `rejects anything that is not an amount`() {
        assertNull(parseAmountMinor(""))
        assertNull(parseAmountMinor("."))
        assertNull(parseAmountMinor("1.234.5"))
        assertNull(parseAmountMinor("12,345"))
        assertNull(parseAmountMinor("-5"))
        assertNull(parseAmountMinor("abc"))
        assertNull(parseAmountMinor("12345678901"))
    }
}
