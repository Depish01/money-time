package dev.depish.money_time.format

/**
 * Money is stored as a whole number of kopecks ([Long]), never as a floating-point number of
 * rubles: `0.1 + 0.2` is not `0.3` in binary floating point, and those errors pile up in sums.
 * Everything that turns user input into an amount, or an amount into text, goes through here.
 */
const val KOPECKS_PER_RUBLE = 100L

/** Keeps sums far away from [Long] overflow and the input field to a sane width. */
const val MAX_AMOUNT_INTEGER_DIGITS = 10

/** Non-breaking, so "12 500 руб." never wraps between the digit groups or before the label. */
private const val NBSP = ' '

/**
 * "12 500 руб.", "1 234,50 $", "−300 руб.". Kopecks (cents) are shown only when there are any.
 * [currency] is an ISO code, see [Currencies]; [withCurrency] false gives the bare number, for
 * places that are already labelled.
 */
fun formatAmount(
    amountMinor: Long,
    currency: String = Currencies.BASE,
    withCurrency: Boolean = true,
): String {
    val magnitude = if (amountMinor < 0) -amountMinor else amountMinor
    val rubles = magnitude / KOPECKS_PER_RUBLE
    val kopecks = magnitude % KOPECKS_PER_RUBLE
    return buildString {
        if (amountMinor < 0) append('−')
        append(groupThousands(rubles))
        if (kopecks != 0L) append(',').append(kopecks.toString().padStart(2, '0'))
        if (withCurrency) append(NBSP).append(Currencies.label(currency))
    }
}

/**
 * A total in [Currencies.BASE]. "≈ " marks one that includes amounts converted from another
 * currency, since the rate of the day is not the rate the money actually moved at.
 */
fun formatTotal(total: ConvertedTotal, withCurrency: Boolean = true): String =
    (if (total.approximate) "≈ " else "") + formatAmount(total.baseMinor, withCurrency = withCurrency)

/** The value an edit field starts from: "1234,50" or "1234" — no grouping, no currency sign. */
fun formatAmountInput(amountMinor: Long): String {
    val rubles = amountMinor / KOPECKS_PER_RUBLE
    val kopecks = amountMinor % KOPECKS_PER_RUBLE
    return if (kopecks == 0L) rubles.toString() else "$rubles,${kopecks.toString().padStart(2, '0')}"
}

/**
 * Parses "1234", "1234,5", "1 234.50" into kopecks. Returns null for anything that is not a
 * non-negative amount with at most two decimals, so a caller never has to guess at rounding.
 */
fun parseAmountMinor(text: String): Long? {
    val cleaned = text.filterNot { it == ' ' || it == NBSP || it == ' ' }.replace(',', '.')
    if (cleaned.isEmpty() || cleaned == ".") return null
    val parts = cleaned.split('.')
    if (parts.size > 2) return null
    val integerPart = parts[0]
    val fractionPart = parts.getOrElse(1) { "" }
    if (!integerPart.all(Char::isDigit) || !fractionPart.all(Char::isDigit)) return null
    if (fractionPart.length > 2) return null
    val significant = integerPart.trimStart('0')
    if (significant.length > MAX_AMOUNT_INTEGER_DIGITS) return null
    val rubles = significant.ifEmpty { "0" }.toLong()
    val kopecks = fractionPart.padEnd(2, '0').toLong()
    return rubles * KOPECKS_PER_RUBLE + kopecks
}

private fun groupThousands(value: Long): String {
    val digits = value.toString()
    val firstGroup = digits.length % 3
    return buildString {
        digits.forEachIndexed { index, digit ->
            if (index > 0 && (index - firstGroup) % 3 == 0) append(NBSP)
            append(digit)
        }
    }
}
