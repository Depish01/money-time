package dev.depish.money_time.format

import java.math.BigDecimal
import java.math.RoundingMode

const val MAX_AMOUNT_EXPRESSION_LENGTH = 100

private val operators = Regex("[+−×÷]")
private val operand = Regex("[0-9]{1,$MAX_AMOUNT_INTEGER_DIGITS}(?:,[0-9]{0,2})?")

sealed interface AmountCalculation {
    data class Total(val amountMinor: Long) : AmountCalculation

    enum class Issue : AmountCalculation {
        EMPTY, INCOMPLETE, INVALID, DIVISION_BY_ZERO, BELOW_MINIMUM, TOO_LARGE,
    }
}

/** Evaluates calculator input and returns a positive amount that fits the normal amount field. */
fun calculateAmountMinor(expression: String): Long? =
    (evaluateAmountExpression(expression) as? AmountCalculation.Total)?.amountMinor

fun evaluateAmountExpression(expression: String): AmountCalculation {
    if (expression.isEmpty()) return AmountCalculation.Issue.EMPTY
    if (expression.length > MAX_AMOUNT_EXPRESSION_LENGTH) return AmountCalculation.Issue.INVALID
    val parts = expression.split(operators)
    val numbers = parts.mapIndexed { index, input ->
        if (input.isEmpty() && index == parts.lastIndex) return AmountCalculation.Issue.INCOMPLETE
        if (!operand.matches(input)) return AmountCalculation.Issue.INVALID
        Fraction(BigDecimal(input.replace(',', '.')))
    }
    var sum = Fraction(BigDecimal.ZERO)
    var term = numbers.first()
    operators.findAll(expression).forEachIndexed { index, match ->
        val next = numbers[index + 1]
        term = when (match.value) {
            "×" -> term * next
            "÷" -> {
                if (next.numerator.signum() == 0) return AmountCalculation.Issue.DIVISION_BY_ZERO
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
    if (rounded.signum() <= 0) return AmountCalculation.Issue.BELOW_MINIMUM
    val amountMinor = parseAmountMinor(rounded.toPlainString()) ?: return AmountCalculation.Issue.TOO_LARGE
    return AmountCalculation.Total(amountMinor)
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
