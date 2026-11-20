package dev.depish.money_time.mobile.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.MAX_AMOUNT_INTEGER_DIGITS
import dev.depish.money_time.format.formatAmountInput
import dev.depish.money_time.format.formatDateTime
import dev.depish.money_time.format.parseAmountMinor
import dev.depish.money_time.mobile.components.CategoryChips
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

private val EXPENSE = TransactionType.EXPENSE.storageValue
private val INCOME = TransactionType.INCOME.storageValue

/**
 * One screen for both cases. [transactionId] null means a new record; otherwise the row is loaded
 * once and the edited copy is written back through the repository, which re-stamps `updatedAt`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditorScreen(
    viewModel: MobileFinanceViewModel,
    transactionId: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expenseCategories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by viewModel.incomeCategories.collectAsStateWithLifecycle()
    val allCategories by viewModel.allCategories.collectAsStateWithLifecycle()

    var existing by remember(transactionId) { mutableStateOf<TransactionEntity?>(null) }
    var loaded by remember(transactionId) { mutableStateOf(transactionId == null) }

    var type by remember(transactionId) { mutableStateOf(EXPENSE) }
    var amountText by remember(transactionId) { mutableStateOf("") }
    var categoryId by remember(transactionId) { mutableStateOf<String?>(null) }
    var timestamp by remember(transactionId) { mutableStateOf(System.currentTimeMillis()) }
    var note by remember(transactionId) { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    LaunchedEffect(transactionId) {
        if (transactionId == null) return@LaunchedEffect
        val transaction = viewModel.loadTransaction(transactionId)
        // TODO(accounts, stage 3): transfers get an editor of their own. This one knows only
        //  expense and income, and saving a transfer through it would require a category.
        if (transaction == null || transaction.type == TransactionType.TRANSFER.storageValue) {
            onClose()
            return@LaunchedEffect
        }
        existing = transaction
        type = transaction.type
        amountText = formatAmountInput(transaction.amountMinor)
        categoryId = transaction.categoryId
        timestamp = transaction.timestamp
        note = transaction.note.orEmpty()
        loaded = true
    }

    val activeCategories = if (type == EXPENSE) expenseCategories else incomeCategories
    // A record booked under a category that was archived since keeps it: show it as a choice too,
    // otherwise the editor would look like the record has no category at all.
    val archivedCurrent = allCategories.firstOrNull {
        it.id == categoryId && it.deleted && it.type == type
    }
    val categories = if (archivedCurrent != null) activeCategories + archivedCurrent else activeCategories
    val amountMinor = parseAmountMinor(amountText) ?: 0L
    val canSave = loaded && amountMinor > 0L && categoryId != null

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(if (transactionId == null) "Новая запись" else "Запись") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    existing?.let { transaction ->
                        IconButton(onClick = {
                            viewModel.delete(transaction)
                            onClose()
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Удалить")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            val options = listOf(EXPENSE to "Расход", INCOME to "Доход")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = type == value,
                        onClick = {
                            if (type != value) {
                                type = value
                                // The picked category belongs to the old type's list.
                                categoryId = null
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    ) {
                        Text(label)
                    }
                }
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { input -> amountText = sanitizeAmountInput(input) },
                label = { Text("Сумма") },
                placeholder = { Text("0") },
                suffix = { Text(Currencies.label(Currencies.BASE)) },
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = MaterialTheme.typography.headlineMedium.fontSize,
                    textAlign = TextAlign.End,
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            Column {
                Text(
                    text = "Категория",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                CategoryChips(
                    categories = categories,
                    selectedId = categoryId,
                    onSelect = { categoryId = it },
                )
            }

            Column {
                Text(
                    text = "Когда",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = { showDatePicker = true }) {
                        Text(formatDateTime(timestamp))
                    }
                    TextButton(onClick = { showTimePicker = true }) { Text("Время") }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Заметка") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = {
                    val chosen = categoryId ?: return@Button
                    viewModel.save(
                        existing = existing,
                        amountMinor = amountMinor,
                        type = type,
                        categoryId = chosen,
                        timestamp = timestamp,
                        note = note.trim().ifBlank { null },
                        onSaved = onClose,
                    )
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            ) {
                Text("Сохранить")
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = toUtcDateMillis(timestamp))
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { timestamp = withDate(timestamp, it) }
                    showDatePicker = false
                }) { Text("Готово") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Отмена") }
            },
        ) {
            DatePicker(state = state)
        }
    }

    if (showTimePicker) {
        val current = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
        val state = rememberTimePickerState(
            initialHour = current.hour,
            initialMinute = current.minute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    timestamp = withTime(timestamp, state.hour, state.minute)
                    showTimePicker = false
                }) { Text("Готово") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Отмена") }
            },
            text = { TimePicker(state = state) },
        )
    }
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

/** [DatePicker] works in UTC midnights, the record in local time; these two keep them apart. */
private fun toUtcDateMillis(timestampMillis: Long): Long {
    val date = Instant.ofEpochMilli(timestampMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

private fun withDate(timestampMillis: Long, utcDateMillis: Long): Long {
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalTime()
    val date = Instant.ofEpochMilli(utcDateMillis).atZone(ZoneOffset.UTC).toLocalDate()
    return LocalDate.from(date).atTime(time).atZone(zone).toInstant().toEpochMilli()
}

private fun withTime(timestampMillis: Long, hour: Int, minute: Int): Long {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
    return date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
}
