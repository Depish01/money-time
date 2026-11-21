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
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.MAX_AMOUNT_INTEGER_DIGITS
import dev.depish.money_time.format.formatAmountInput
import dev.depish.money_time.format.formatDateTime
import dev.depish.money_time.format.parseAmountMinor
import dev.depish.money_time.mobile.components.AccountPicker
import dev.depish.money_time.mobile.components.CategoryChips
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

private val EXPENSE = TransactionType.EXPENSE.storageValue
private val INCOME = TransactionType.INCOME.storageValue
private val TRANSFER = TransactionType.TRANSFER.storageValue

/**
 * One screen for expenses, income and transfers. [transactionId] null means a new record;
 * otherwise the row is loaded once and the edited copy is written back through the repository,
 * which re-stamps `updatedAt`. [initialType] picks the type a new record starts with.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditorScreen(
    viewModel: MobileFinanceViewModel,
    transactionId: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initialType: String = EXPENSE,
) {
    val expenseCategories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by viewModel.incomeCategories.collectAsStateWithLifecycle()
    val allCategories by viewModel.allCategories.collectAsStateWithLifecycle()
    val activeAccounts by viewModel.accounts.collectAsStateWithLifecycle()
    val allAccounts by viewModel.allAccounts.collectAsStateWithLifecycle()
    val defaultAccountId by viewModel.defaultAccountId.collectAsStateWithLifecycle()
    val converter by viewModel.converter.collectAsStateWithLifecycle()

    var existing by remember(transactionId) { mutableStateOf<TransactionEntity?>(null) }
    var loaded by remember(transactionId) { mutableStateOf(transactionId == null) }

    var type by remember(transactionId) { mutableStateOf(initialType) }
    var amountText by remember(transactionId) { mutableStateOf("") }
    var categoryId by remember(transactionId) { mutableStateOf<String?>(null) }
    var accountId by remember(transactionId) { mutableStateOf<String?>(null) }
    var toAccountId by remember(transactionId) { mutableStateOf<String?>(null) }
    var toAmountText by remember(transactionId) { mutableStateOf("") }
    // Until the user types it, the received amount follows the official rate as a suggestion.
    var toAmountEdited by remember(transactionId) { mutableStateOf(false) }
    var timestamp by remember(transactionId) { mutableStateOf(System.currentTimeMillis()) }
    var note by remember(transactionId) { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    LaunchedEffect(transactionId) {
        if (transactionId == null) return@LaunchedEffect
        val transaction = viewModel.loadTransaction(transactionId)
        if (transaction == null) {
            onClose()
            return@LaunchedEffect
        }
        existing = transaction
        type = transaction.type
        amountText = formatAmountInput(transaction.amountMinor)
        categoryId = transaction.categoryId
        accountId = transaction.accountId
        toAccountId = transaction.toAccountId
        toAmountText = transaction.toAmountMinor?.let(::formatAmountInput).orEmpty()
        toAmountEdited = transaction.toAmountMinor != null
        timestamp = transaction.timestamp
        note = transaction.note.orEmpty()
        loaded = true
    }

    // A new record starts on the default account as soon as it is known.
    LaunchedEffect(defaultAccountId, loaded) {
        if (transactionId == null && accountId == null) accountId = defaultAccountId
    }

    val accountsById = allAccounts.associateBy { it.id }
    val account = accountId?.let(accountsById::get)
    val toAccount = toAccountId?.let(accountsById::get)
    // A record on an account archived since keeps it: offer it too, like archived categories.
    fun choicesWith(current: AccountEntity?) =
        if (current != null && current.deleted) activeAccounts + current else activeAccounts

    val amountMinor = parseAmountMinor(amountText) ?: 0L
    val currency = account?.currency ?: Currencies.BASE
    val toCurrency = toAccount?.currency ?: Currencies.BASE
    val sameCurrency = currency == toCurrency

    // Keeps the suggestion current while the user changes the amount or the accounts.
    LaunchedEffect(type, amountMinor, currency, toCurrency, converter, toAmountEdited) {
        if (type != TRANSFER || toAmountEdited || sameCurrency) return@LaunchedEffect
        toAmountText = converter.convert(amountMinor, currency, toCurrency)
            ?.takeIf { amountMinor > 0 }
            ?.let(::formatAmountInput)
            .orEmpty()
    }

    val toAmountMinor = if (sameCurrency) amountMinor else parseAmountMinor(toAmountText) ?: 0L

    val canSave = loaded && amountMinor > 0L && account != null && when (type) {
        TRANSFER -> toAccount != null && toAccount.id != account.id && toAmountMinor > 0L
        else -> categoryId != null
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            transactionId != null -> "Запись"
                            type == TRANSFER -> "Новый перевод"
                            else -> "Новая запись"
                        },
                    )
                },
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
            val options = listOf(EXPENSE to "Расход", INCOME to "Доход", TRANSFER to "Перевод")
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

            if (type == TRANSFER) {
                AccountPicker(
                    label = "Откуда",
                    accounts = choicesWith(account),
                    selected = account,
                    onSelect = { accountId = it.id },
                )
                AmountField(
                    label = if (sameCurrency) "Сумма" else "Списано",
                    value = amountText,
                    currency = currency,
                    onValueChange = { amountText = it },
                )
                AccountPicker(
                    label = "Куда",
                    accounts = choicesWith(toAccount).filter { it.id != accountId },
                    selected = toAccount,
                    onSelect = {
                        toAccountId = it.id
                        // A new currency pair: the old figure no longer means anything.
                        toAmountEdited = false
                    },
                )
                if (toAccount != null && !sameCurrency) {
                    Column {
                        AmountField(
                            label = "Получено",
                            value = toAmountText,
                            currency = toCurrency,
                            onValueChange = {
                                toAmountText = it
                                toAmountEdited = true
                            },
                        )
                        Text(
                            text = transferHint(amountMinor, currency, toAmountMinor, toCurrency, toAmountEdited),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                        )
                    }
                }
                if (toAccount != null && toAccount.id == accountId) {
                    Text(
                        text = "Выберите два разных счёта",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            } else {
                AccountPicker(
                    label = "Счёт",
                    accounts = choicesWith(account),
                    selected = account,
                    onSelect = { accountId = it.id },
                )
                AmountField(
                    label = "Сумма",
                    value = amountText,
                    currency = currency,
                    onValueChange = { amountText = it },
                )

                val activeCategories = if (type == EXPENSE) expenseCategories else incomeCategories
                // A record booked under a category that was archived since keeps it: show it as a
                // choice too, otherwise the editor would look like the record has no category.
                val archivedCurrent = allCategories.firstOrNull {
                    it.id == categoryId && it.deleted && it.type == type
                }
                val categories =
                    if (archivedCurrent != null) activeCategories + archivedCurrent else activeCategories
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
                    val from = account ?: return@Button
                    val cleanNote = note.trim().ifBlank { null }
                    if (type == TRANSFER) {
                        val to = toAccount ?: return@Button
                        viewModel.saveTransfer(
                            existing = existing,
                            fromAccountId = from.id,
                            amountMinor = amountMinor,
                            toAccountId = to.id,
                            toAmountMinor = toAmountMinor,
                            timestamp = timestamp,
                            note = cleanNote,
                            onSaved = onClose,
                        )
                    } else {
                        viewModel.save(
                            existing = existing,
                            amountMinor = amountMinor,
                            type = type,
                            categoryId = categoryId ?: return@Button,
                            accountId = from.id,
                            timestamp = timestamp,
                            note = cleanNote,
                            onSaved = onClose,
                        )
                    }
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

@Composable
private fun AmountField(label: String, value: String, currency: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(sanitizeAmountInput(it)) },
        label = { Text(label) },
        placeholder = { Text("0") },
        suffix = { Text(Currencies.label(currency)) },
        singleLine = true,
        textStyle = TextStyle(
            fontSize = MaterialTheme.typography.headlineMedium.fontSize,
            textAlign = TextAlign.End,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Under the received amount: the rate the two figures imply, which is what the user wants to
 * compare with the bank statement, and where a suggested figure came from.
 */
private fun transferHint(
    amountMinor: Long,
    currency: String,
    toAmountMinor: Long,
    toCurrency: String,
    edited: Boolean,
): String {
    if (amountMinor <= 0 || toAmountMinor <= 0) return "Сумма, которая пришла на счёт, — из выписки банка"
    // Quoted the way rates are usually read, as "1 $ = 2,99 руб." rather than "1 руб. = 0,334 $":
    // per one unit of whichever side is worth more.
    val (unit, unitMinor, other, otherMinor) = if (toAmountMinor >= amountMinor) {
        Quote(currency, amountMinor, toCurrency, toAmountMinor)
    } else {
        Quote(toCurrency, toAmountMinor, currency, amountMinor)
    }
    val rate = BigDecimal(otherMinor).divide(BigDecimal(unitMinor), 4, RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString().replace('.', ',')
    val implied = "1 ${Currencies.label(unit)} = $rate ${Currencies.label(other)}"
    return if (edited) "Курс перевода: $implied" else "По курсу НБРБ: $implied. Исправьте по выписке банка"
}

private data class Quote(val unit: String, val unitMinor: Long, val other: String, val otherMinor: Long)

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
