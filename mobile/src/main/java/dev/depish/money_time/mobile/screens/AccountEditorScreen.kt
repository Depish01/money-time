package dev.depish.money_time.mobile.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.MAX_AMOUNT_INTEGER_DIGITS
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatAmountInput
import dev.depish.money_time.format.parseAmountMinor
import dev.depish.money_time.icons.accountIconNames
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.mobile.viewmodel.AccountsViewModel

private const val MAX_ACCOUNT_NAME_LENGTH = 24

/**
 * [accountId] null creates an account. The currency can only be chosen while the account has no
 * records: their amounts are in that currency and would silently change value otherwise.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountEditorScreen(
    viewModel: AccountsViewModel,
    accountId: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.accounts.collectAsStateWithLifecycle()
    val all = ui.active + ui.archived
    val existingRow = accountId?.let { id -> all.firstOrNull { it.account.id == id } }
    val existing = existingRow?.account

    var name by remember(accountId) { mutableStateOf("") }
    var icon by remember(accountId) { mutableStateOf(accountIconNames.first()) }
    var currency by remember(accountId) { mutableStateOf(Currencies.BASE) }
    var openingText by remember(accountId) { mutableStateOf("") }
    var loaded by remember(accountId) { mutableStateOf(accountId == null) }
    var currencyLocked by remember(accountId) { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }

    LaunchedEffect(accountId, existing != null) {
        if (loaded || existing == null) return@LaunchedEffect
        name = existing.name
        icon = existing.icon
        currency = existing.currency
        openingText = signedInput(existing.openingBalanceMinor)
        currencyLocked = viewModel.hasRecords(existing.id)
        loaded = true
    }

    val trimmed = name.trim()
    val nameTaken = ui.active.any { it.account.id != accountId && it.account.name.equals(trimmed, ignoreCase = true) }
    val opening = parseSigned(openingText)
    val canSave = loaded && trimmed.isNotEmpty() && !nameTaken && opening != null
    val canArchive = existing != null && !existing.deleted && ui.active.size > 1

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(if (existing != null) "Счёт" else "Новый счёт") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (existing != null && !existing.deleted) {
                        IconButton(onClick = { confirmArchive = true }, enabled = canArchive) {
                            Icon(Icons.Filled.Archive, contentDescription = "В архив")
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
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_ACCOUNT_NAME_LENGTH) },
                label = { Text("Название") },
                placeholder = { Text("Карта, Наличные, Копилка") },
                singleLine = true,
                isError = nameTaken,
                supportingText = { if (nameTaken) Text("Такой счёт уже есть") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            CurrencyField(
                currency = currency,
                locked = currencyLocked,
                onSelect = { currency = it },
            )

            OutlinedTextField(
                value = openingText,
                onValueChange = { openingText = sanitizeSigned(it) },
                label = { Text("Начальный остаток") },
                placeholder = { Text("0") },
                suffix = { Text(Currencies.label(currency)) },
                singleLine = true,
                supportingText = {
                    Text("Сколько было на счёте до первой записи. Для кредитки — со знаком минус")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )

            Column {
                Text(
                    text = "Иконка",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    accountIconNames.forEach { candidate ->
                        FilledTonalIconToggleButton(
                            checked = icon == candidate,
                            onCheckedChange = { icon = candidate },
                        ) {
                            Icon(categoryIconFor(candidate), contentDescription = null)
                        }
                    }
                }
            }

            if (existing != null && !existing.deleted && !canArchive) {
                Text(
                    text = "Это единственный счёт, его нельзя убрать в архив",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = {
                    viewModel.saveAccount(
                        existing = existing,
                        name = name,
                        icon = icon,
                        currency = currency,
                        openingBalanceMinor = opening ?: return@Button,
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

    if (confirmArchive && existing != null) {
        val balance = existingRow?.balanceMinor ?: 0L
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text("Убрать «${existing.name}» в архив?") },
            text = {
                Text(
                    buildString {
                        append("Счёт пропадёт из выбора и из суммы «Всего». Старые записи его сохранят, ")
                        append("а вернуть счёт можно из архива на вкладке «Счета».")
                        if (balance != 0L) {
                            append("\n\nНа счёте остаётся ${formatAmount(balance, existing.currency)}. ")
                            append("Если деньги переложены на другой счёт, сначала запишите перевод.")
                        }
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmArchive = false
                    viewModel.setArchived(existing.id, archived = true)
                    onClose()
                }) { Text("В архив") }
            },
            dismissButton = { TextButton(onClick = { confirmArchive = false }) { Text("Отмена") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyField(currency: String, locked: Boolean, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded && !locked, onExpandedChange = { if (!locked) expanded = it }) {
        OutlinedTextField(
            value = "${Currencies.name(currency)} (${Currencies.label(currency)})",
            onValueChange = {},
            readOnly = true,
            enabled = !locked,
            singleLine = true,
            label = { Text("Валюта") },
            supportingText = {
                if (locked) Text("На счёте уже есть записи в этой валюте, поменять её нельзя")
            },
            trailingIcon = { if (!locked) ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded && !locked, onDismissRequest = { expanded = false }) {
            Currencies.supported.forEach { candidate ->
                DropdownMenuItem(
                    text = { Text("${candidate.name} (${candidate.label})") },
                    onClick = {
                        onSelect(candidate.code)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** "-1250,50" for an overdrawn card; the field accepts a leading minus. */
private fun signedInput(amountMinor: Long): String =
    if (amountMinor < 0) "-" + formatAmountInput(-amountMinor) else if (amountMinor == 0L) "" else formatAmountInput(amountMinor)

/** Empty means zero; otherwise an optional minus and an amount [parseAmountMinor] accepts. */
private fun parseSigned(text: String): Long? {
    if (text.isEmpty() || text == "-") return 0L
    val negative = text.startsWith('-')
    val magnitude = parseAmountMinor(text.removePrefix("-")) ?: return null
    return if (negative) -magnitude else magnitude
}

private fun sanitizeSigned(input: String): String {
    val negative = input.trimStart().startsWith('-')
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
    return (if (negative) "-" else "") + builder
}
