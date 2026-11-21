package dev.depish.money_time.rates

import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.format.Currencies
import java.math.BigDecimal
import java.math.RoundingMode

/** An amount in one currency, in its minor units. */
data class CurrencyAmount(val currency: String, val amountMinor: Long)

/**
 * Converts into [Currencies.BASE] at the stored rates. Arithmetic is in [BigDecimal] and rounded
 * once, at the end of each conversion, to whole kopecks.
 *
 * Only used for totals and statistics. Individual records always keep and show their own currency.
 */
class CurrencyConverter(rates: List<ExchangeRateEntity>) {

    /** BYN per one unit of each currency. */
    private val basePerUnit: Map<String, BigDecimal> = rates.mapNotNull { rate ->
        val value = rate.rate.toBigDecimalOrNull() ?: return@mapNotNull null
        if (rate.scale <= 0 || value.signum() <= 0) return@mapNotNull null
        rate.currency to value.divide(BigDecimal(rate.scale), 10, RoundingMode.HALF_UP)
    }.toMap()

    fun hasRate(currency: String): Boolean = currency == Currencies.BASE || currency in basePerUnit

    /** Null when there is no rate for [currency]: better no number than a wrong one. */
    fun toBase(amountMinor: Long, currency: String): Long? {
        if (currency == Currencies.BASE) return amountMinor
        val perUnit = basePerUnit[currency] ?: return null
        // Minor units times BYN-per-unit gives BYN minor units: both sides have two decimals.
        return BigDecimal(amountMinor).multiply(perUnit).setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

    /** The reverse of [toBase]; null when there is no rate. */
    fun fromBase(baseMinor: Long, currency: String): Long? {
        if (currency == Currencies.BASE) return baseMinor
        val perUnit = basePerUnit[currency] ?: return null
        return BigDecimal(baseMinor).divide(perUnit, 0, RoundingMode.HALF_UP).longValueExact()
    }

    /**
     * What [amountMinor] of [from] is worth in [to] at the official rates, via the base currency.
     * Only a suggestion for a transfer form: a bank's own rate and fees differ.
     */
    fun convert(amountMinor: Long, from: String, to: String): Long? {
        if (from == to) return amountMinor
        val base = toBase(amountMinor, from) ?: return null
        return fromBase(base, to)
    }

    /** Sums [amounts] into one base-currency total, keeping track of what was converted or missing. */
    fun total(amounts: Iterable<CurrencyAmount>): ConvertedTotal {
        var base = 0L
        var approximate = false
        val missing = mutableSetOf<String>()
        for ((currency, amountMinor) in amounts) {
            if (amountMinor == 0L) continue
            val converted = toBase(amountMinor, currency)
            if (converted == null) {
                missing += currency
            } else {
                base += converted
                if (currency != Currencies.BASE) approximate = true
            }
        }
        return ConvertedTotal(base, approximate, missing)
    }

    companion object {
        val EMPTY = CurrencyConverter(emptyList())
    }
}
