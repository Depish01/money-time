package dev.depish.money_time.format

/**
 * A sum over records in several currencies, expressed in [Currencies.BASE].
 *
 * [approximate] is set once any foreign amount went into it: it was converted at today's rate,
 * not at the rate the money actually moved at. [missingCurrencies] are currencies that had no rate
 * at all; their amounts are left out of [baseMinor] rather than guessed, and the UI says so.
 */
data class ConvertedTotal(
    val baseMinor: Long,
    val approximate: Boolean = false,
    val missingCurrencies: Set<String> = emptySet(),
) {
    val isComplete: Boolean get() = missingCurrencies.isEmpty()

    operator fun plus(other: ConvertedTotal) = ConvertedTotal(
        baseMinor + other.baseMinor,
        approximate || other.approximate,
        missingCurrencies + other.missingCurrencies,
    )

    operator fun minus(other: ConvertedTotal) = ConvertedTotal(
        baseMinor - other.baseMinor,
        approximate || other.approximate,
        missingCurrencies + other.missingCurrencies,
    )

    companion object {
        val ZERO = ConvertedTotal(0)
    }
}
