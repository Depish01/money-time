package dev.depish.money_time.mobile.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import dev.depish.money_time.format.MAX_AMOUNT_EXPRESSION_LENGTH
import dev.depish.money_time.format.MAX_AMOUNT_INTEGER_DIGITS
import dev.depish.money_time.format.calculateAmountMinor
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatAmountInput
import dev.depish.money_time.format.parseAmountMinor

private const val OPERATORS = "+−×÷"
private val operatorPattern = Regex("[+−×÷]")
private val keys = listOf("789÷", "456×", "123−", ",0⌫+")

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
    val result = remember(expression) { calculateAmountMinor(expression) }
    val formatted = result?.let { formatAmount(it, currency) }
    val panelHeight = LocalConfiguration.current.screenHeightDp.dp * 0.62f

    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = panelHeight).navigationBarsPadding().padding(horizontal = 16.dp),
        ) {
            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Калькулятор", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { expression = "" }, enabled = expression.isNotEmpty()) { Text("Очистить") }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Закрыть калькулятор")
                    }
                }
                Text(
                    text = expression.replace(operatorPattern) { " ${it.value} " }.ifEmpty { "0" },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatted ?: "—",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                keys.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { key ->
                            FilledTonalButton(
                                onClick = { expression = expression.withKey(key) },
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
