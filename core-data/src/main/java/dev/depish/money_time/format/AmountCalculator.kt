package dev.depish.money_time.format

import java.math.BigDecimal
import java.math.RoundingMode

const val MAX_AMOUNT_EXPRESSION_LENGTH = 100

private val operators = Regex("[+−×÷]")
private val operand = Regex("[0-9]{1,$MAX_AMOUNT_INTEGER_DIGITS}(?:,[0-9]{0,2})?")

/** Evaluates calculator input and returns a positive amount that fits the normal amount field. */
fun calculateAmountMinor(expression: String): Long? {
    if (expression.isEmpty() || expression.length > MAX_AMOUNT_EXPRESSION_LENGTH) return null
    val numbers = expression.split(operators).map { input ->
        if (!operand.matches(input)) return null
        Fraction(BigDecimal(input.replace(',', '.')))
    }
    var sum = Fraction(BigDecimal.ZERO)
    var term = numbers.first()
    operators.findAll(expression).forEachIndexed { index, match ->
        val next = numbers[index + 1]
        term = when (match.value) {
            "×" -> term * next
            "÷" -> {
                if (next.numerator.signum() == 0) return null
                term / next
            }
            else -> {
                sum += term
                if (match.value == "−") -next else next
            }
        }
    }
    val result = sum + term
    val rounded = result.numerator.divide(result.denominator, 2, RoundingMode.HALF_UP)
    return parseAmountMinor(rounded.toPlainString())?.takeIf { it > 0 }
}

// Keep division exact until the result is rounded to the currency's minor units.
private data class Fraction(val numerator: BigDecimal, val denominator: BigDecimal = BigDecimal.ONE) {
    operator fun plus(other: Fraction) = Fraction(
        numerator * other.denominator + other.numerator * denominator,
        denominator * other.denominator,
    )

    operator fun times(other: Fraction) = Fraction(numerator * other.numerator, denominator * other.denominator)
    operator fun div(other: Fraction) = Fraction(numerator * other.denominator, denominator * other.numerator)
    operator fun unaryMinus() = Fraction(-numerator, denominator)
}
