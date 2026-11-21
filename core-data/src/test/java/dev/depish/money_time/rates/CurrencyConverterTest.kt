package dev.depish.money_time.rates

import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrencyConverterTest {

    private fun rate(currency: String, rate: String, scale: Int = 1) =
        ExchangeRateEntity(currency, scale, rate, date = "2026-11-20", fetchedAt = 0)

    private val converter = CurrencyConverter(
        listOf(
            rate("USD", "3.2405"),
            // The bank quotes some currencies per 100 or 1000 units.
            rate("RUB", "3.4810", scale = 100),
        ),
    )

    @Test
    fun `base currency passes through untouched`() {
        assertEquals(12_345L, converter.toBase(12_345, "BYN"))
    }

    @Test
    fun `converts at the quoted rate and scale, rounding to whole kopecks`() {
        // 10.00 USD × 3.2405 = 32.405 → 32.41 BYN (half up).
        assertEquals(3_241L, converter.toBase(1_000, "USD"))
        // 1 000.00 RUB × 3.4810 / 100 = 34.81 BYN.
        assertEquals(3_481L, converter.toBase(100_000, "RUB"))
    }

    @Test
    fun `converts between two foreign currencies through the base one`() {
        // 32.41 BYN back to dollars: 3241 / 3.2405 = 1000.15… → 10.00 USD.
        assertEquals(1_000L, converter.fromBase(3_241, "USD"))
        // 10 USD → 32.41 BYN → 931.05 RUB (3241 / 0.03481 = 93105.4…).
        assertEquals(93_105L, converter.convert(1_000, "USD", "RUB"))
        assertEquals(1_000L, converter.convert(1_000, "USD", "USD"))
        assertNull(converter.convert(1_000, "USD", "EUR"))
    }

    @Test
    fun `no rate means no number rather than a wrong one`() {
        assertNull(converter.toBase(1_000, "EUR"))
    }

    @Test
    fun `a total marks conversions and leaves out what it cannot convert`() {
        val total = converter.total(
            listOf(
                CurrencyAmount("BYN", 5_000),
                CurrencyAmount("USD", 1_000),
                CurrencyAmount("EUR", 2_000),
            ),
        )

        assertEquals(8_241L, total.baseMinor)
        assertTrue(total.approximate)
        assertEquals(setOf("EUR"), total.missingCurrencies)
    }

    @Test
    fun `a total in the base currency alone is exact`() {
        val total = converter.total(listOf(CurrencyAmount("BYN", 5_000), CurrencyAmount("BYN", 250)))

        assertEquals(ConvertedTotal(5_250), total)
        assertFalse(total.approximate)
    }

    @Test
    fun `totals combine flags when subtracted`() {
        val income = ConvertedTotal(10_000)
        val expense = ConvertedTotal(3_241, approximate = true, missingCurrencies = setOf("EUR"))

        assertEquals(ConvertedTotal(6_759, approximate = true, missingCurrencies = setOf("EUR")), income - expense)
    }

    @Test
    fun `amounts are labelled with their own currency`() {
        val nbsp = ' '
        assertEquals("12,50$nbsp$", formatAmount(1_250, "USD"))
        assertEquals("1${nbsp}000$nbsp₽", formatAmount(100_000, "RUB"))
        assertEquals("5${nbsp}CHF", formatAmount(500, "CHF"))
        assertEquals("≈ 32,41${nbsp}руб.", formatTotal(ConvertedTotal(3_241, approximate = true)))
    }
}
