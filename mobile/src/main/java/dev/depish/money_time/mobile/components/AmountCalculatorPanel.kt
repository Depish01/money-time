package dev.depish.money_time.mobile.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.depish.money_time.format.AmountCalculation
import dev.depish.money_time.format.MAX_AMOUNT_EXPRESSION_LENGTH
import dev.depish.money_time.format.MAX_AMOUNT_INTEGER_DIGITS
import dev.depish.money_time.format.evaluateAmountExpression
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatAmountInput
import dev.depish.money_time.format.parseAmountMinor

private const val OPERATORS = "+−×÷"
private val expressionToken = Regex("[0-9,]+|[+−×÷]")
private val keys = listOf("789÷", "456×", "123−", ",0⌫+")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AmountCalculatorPanel(
    initialAmount: String,
    currency: String,
    onDismiss: () -> Unit,
    onApply: (Long) -> Unit,
) {
    var expression by rememberSaveable {
        mutableStateOf(parseAmountMinor(initialAmount)?.let(::formatAmountInput).orEmpty())
    }
    var editedOperandIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var replaceOperandOnInput by rememberSaveable { mutableStateOf(false) }
    val tokens = remember(expression) { expressionToken.findAll(expression).toList() }
    val editedOperand = editedOperandIndex?.let(tokens::getOrNull)
    val evaluation = remember(expression) { evaluateAmountExpression(expression) }
    val result = (evaluation as? AmountCalculation.Total)?.amountMinor
    val formatted = result?.let { formatAmount(it, currency) }
    val message = when (evaluation) {
        AmountCalculation.Issue.INCOMPLETE -> "Введите число после знака"
        AmountCalculation.Issue.INVALID -> "Проверьте выражение"
        AmountCalculation.Issue.DIVISION_BY_ZERO -> "На ноль делить нельзя"
        AmountCalculation.Issue.BELOW_MINIMUM -> "Минимальная сумма — ${formatAmount(1, currency)}"
        AmountCalculation.Issue.TOO_LARGE -> "Сумма слишком большая"
        else -> ""
    }
    val panelHeight = LocalConfiguration.current.screenHeightDp.dp * 0.62f

    fun pressKey(key: Char) {
        if (editedOperand == null) {
            expression = expression.withKey(key)
            return
        }
        if (key in OPERATORS) return
        val input = if (replaceOperandOnInput && key != '⌫') "" else editedOperand.value
        val replacement = input.withKey(key).ifEmpty { "0" }
        val updated = expression.replaceRange(editedOperand.range, replacement)
        if (updated.length <= MAX_AMOUNT_EXPRESSION_LENGTH) {
            expression = updated
            replaceOperandOnInput = false
        }
    }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = panelHeight).navigationBarsPadding().padding(horizontal = 16.dp),
        ) {
            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Калькулятор", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (editedOperand != null) {
                        TextButton(onClick = { editedOperandIndex = null }) { Text("Готово") }
                    } else {
                        TextButton(onClick = { expression = "" }, enabled = expression.isNotEmpty()) { Text("Очистить") }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Закрыть калькулятор")
                    }
                }
                if (tokens.isEmpty()) {
                    Text("0", style = MaterialTheme.typography.bodyLarge)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        tokens.forEachIndexed { index, token ->
                            if (token.value.length == 1 && token.value[0] in OPERATORS) {
                                Text(
                                    text = token.value,
                                    modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 4.dp),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            } else {
                                FilterChip(
                                    selected = index == editedOperandIndex,
                                    onClick = {
                                        val nextIndex = index.takeUnless { it == editedOperandIndex }
                                        editedOperandIndex = nextIndex
                                        replaceOperandOnInput = nextIndex != null
                                    },
                                    label = { Text(token.value, style = MaterialTheme.typography.bodyLarge) },
                                )
                            }
                        }
                    }
                }
                Text(
                    text = formatted ?: "—",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = message,
                    color = if (evaluation == AmountCalculation.Issue.INCOMPLETE) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    minLines = 1,
                )
                keys.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { key ->
                            FilledTonalButton(
                                onClick = { pressKey(key) },
                                enabled = editedOperand == null || key !in OPERATORS,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (key == '⌫') {
                                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Удалить символ")
                                } else {
                                    Text(key.toString(), style = MaterialTheme.typography.titleLarge)
                                }
                            }
                        }
                    }
                }
            }
            Button(
                onClick = { result?.let(onApply) },
                enabled = result != null,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) { Text(if (formatted == null) "Подставить" else "Подставить $formatted") }
        }
    }
}

private fun String.withKey(key: Char): String {
    if (key == '⌫') return dropLast(1)
    val last = lastOrNull()
    if (key in OPERATORS && last != null && last in OPERATORS) return dropLast(1) + key
    val currentOperand = takeLastWhile { it !in OPERATORS }
    val next = when {
        key in OPERATORS -> if (currentOperand.isEmpty()) this else trimEnd(',') + key
        key == ',' && ',' in currentOperand -> this
        key == ',' && currentOperand.isEmpty() -> this + "0,"
        key == ',' -> this + key
        ',' in currentOperand -> if (currentOperand.substringAfter(',').length < 2) this + key else this
        currentOperand == "0" -> dropLast(1) + key
        currentOperand.length < MAX_AMOUNT_INTEGER_DIGITS -> this + key
        else -> this
    }
    return if (next.length <= MAX_AMOUNT_EXPRESSION_LENGTH) next else this
}
