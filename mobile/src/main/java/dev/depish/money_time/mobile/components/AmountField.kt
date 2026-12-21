package dev.depish.money_time.mobile.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.MAX_AMOUNT_INTEGER_DIGITS

/** A large amount field with the currency as suffix; input is kept to what parseAmountMinor accepts. */
@Composable
fun AmountField(
    label: String,
    value: String,
    currency: String,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    onCalculator: (() -> Unit)? = null,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(sanitizeAmountInput(it)) },
        label = { Text(label) },
        placeholder = { Text("0") },
        suffix = { Text(Currencies.label(currency)) },
        trailingIcon = onCalculator?.let { open ->
            {
                IconButton(onClick = open) {
                    Icon(Icons.Filled.Calculate, contentDescription = "Открыть калькулятор: $label")
                }
            }
        },
        readOnly = readOnly,
        singleLine = true,
        textStyle = TextStyle(
            fontSize = MaterialTheme.typography.headlineMedium.fontSize,
            textAlign = TextAlign.End,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Keeps the field to something [parseAmountMinor] accepts: digits, one decimal separator (shown
 * as the Russian comma whichever key was pressed) and at most two digits after it.
 */
private fun sanitizeAmountInput(input: String): String {
    val builder = StringBuilder()
    var separatorSeen = false
    var integerDigits = 0
    var fractionDigits = 0
    for (char in input) {
        when {
            char == ',' || char == '.' -> if (!separatorSeen) {
                separatorSeen = true
                builder.append(',')
            }
            !char.isDigit() -> Unit
            separatorSeen -> if (fractionDigits < 2) {
                fractionDigits++
                builder.append(char)
            }
            integerDigits < MAX_AMOUNT_INTEGER_DIGITS -> {
                integerDigits++
                builder.append(char)
            }
        }
    }
    return builder.toString()
}
