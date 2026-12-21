package dev.depish.money_time.mobile.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatAmountInput
import dev.depish.money_time.format.formatTotal
import dev.depish.money_time.format.parseAmountMinor
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.mobile.components.AmountField
import dev.depish.money_time.mobile.components.AmountCalculatorPanel
import dev.depish.money_time.mobile.components.TransactionDatePicker
import dev.depish.money_time.mobile.components.accountTitle
import dev.depish.money_time.mobile.viewmodel.AccountsViewModel
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import kotlin.math.roundToInt

internal sealed interface OperationDestination {
    val id: String

    data class Category(override val id: String) : OperationDestination
    data class Account(override val id: String) : OperationDestination
}

private enum class CalculatorField { SOURCE, RECEIVED }

@Composable
internal fun AccountsEntryScreen(
    viewModel: AccountsViewModel,
    financeViewModel: MobileFinanceViewModel,
    contentPadding: PaddingValues,
    onPick: (String, OperationDestination) -> Unit,
    onTransfer: (String?) -> Unit,
) {
    val ui by viewModel.accounts.collectAsStateWithLifecycle()
    val categories by financeViewModel.expenseCategories.collectAsStateWithLifecycle()
    val categoryExpenses by financeViewModel.monthExpensesByCategory.collectAsStateWithLifecycle()
    val defaultAccountId by financeViewModel.defaultAccountId.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedAccount = ui.active.firstOrNull { it.account.id == (selectedId ?: defaultAccountId) }?.account
        ?: ui.active.firstOrNull()?.account
    OperationPicker(
        accounts = ui.active.map { it.account },
        categories = categories,
        categoryExpenses = categoryExpenses,
        selectedAccount = selectedAccount,
        selectedDestination = null,
        selectingTransfer = false,
        onAccount = { selectedId = it.id },
        onPick = { source, destination -> onPick(source.id, destination) },
        balances = ui.active.associate { it.account.id to it.balanceMinor },
        total = ui.total,
        onTransfer = { onTransfer(selectedAccount?.id) },
        modifier = Modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(contentPadding),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickExpenseScreen(
    viewModel: MobileFinanceViewModel,
    initialAccountId: String?,
    initialDestination: OperationDestination?,
    startWithTransfer: Boolean,
    onClose: () -> Unit,
    onIncome: () -> Unit,
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val categories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val defaultAccountId by viewModel.defaultAccountId.collectAsStateWithLifecycle()
    val converter by viewModel.converter.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    var accountId by rememberSaveable { mutableStateOf(initialAccountId) }
    var sourceExpanded by rememberSaveable { mutableStateOf(initialAccountId == null) }
    var destinationId by rememberSaveable { mutableStateOf(initialDestination?.id) }
    var transfer by rememberSaveable { mutableStateOf(startWithTransfer) }
    var choosing by rememberSaveable { mutableStateOf(initialDestination == null) }
    var amount by rememberSaveable { mutableStateOf("") }
    var received by rememberSaveable { mutableStateOf("") }
    var editedCurrencyPair by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var timestamp by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var calculatorField by rememberSaveable { mutableStateOf<CalculatorField?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    val account = accounts.firstOrNull { it.id == (accountId ?: defaultAccountId) }
        ?: accounts.firstOrNull().takeIf { accountId == null }
    val category = categories.firstOrNull { !transfer && it.id == destinationId }
    val toAccount = accounts.firstOrNull { transfer && it.id == destinationId && it.id != account?.id }
    val destinationName = category?.name ?: toAccount?.name
    val editing = !choosing && account != null && destinationName != null
    val amountMinor = parseAmountMinor(amount) ?: 0L
    val fromCurrency = account?.currency ?: Currencies.BASE
    val toCurrency = toAccount?.currency ?: fromCurrency
    val crossCurrency = fromCurrency != toCurrency
    val currencyPair = "$fromCurrency/$toCurrency"
    val manualReceived = editedCurrencyPair == currencyPair
    val receivedText = if (manualReceived) received else {
        converter.convert(amountMinor, fromCurrency, toCurrency)?.takeIf { amountMinor > 0 }
            ?.let(::formatAmountInput).orEmpty()
    }
    val receivedMinor = if (crossCurrency) parseAmountMinor(receivedText) ?: 0L else amountMinor
    val activeCalculator = calculatorField.takeIf { editing && (it != CalculatorField.RECEIVED || crossCurrency) }
    val openCalculator: (CalculatorField) -> Unit = { field ->
        keyboard?.hide()
        focusManager.clearFocus()
        calculatorField = field
    }
    val back = {
        if (activeCalculator != null) {
            calculatorField = null
        } else if (editing) {
            keyboard?.hide()
            focusManager.clearFocus()
            choosing = true
        } else {
            onClose()
        }
    }
    BackHandler(enabled = editing || saving) { if (!saving) back() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (transfer) "Новый перевод" else "Новый расход") },
                navigationIcon = {
                    IconButton(onClick = back, enabled = !saving) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )
        },
        bottomBar = {
            if (activeCalculator != null) {
                AmountCalculatorPanel(
                    initialAmount = if (activeCalculator == CalculatorField.RECEIVED) receivedText else amount,
                    currency = if (activeCalculator == CalculatorField.RECEIVED) toCurrency else fromCurrency,
                    onDismiss = { calculatorField = null },
                    onApply = { minor ->
                        if (activeCalculator == CalculatorField.RECEIVED) {
                            editedCurrencyPair = currencyPair
                            received = formatAmountInput(minor)
                        } else {
                            amount = formatAmountInput(minor)
                        }
                        calculatorField = null
                    },
                )
            } else if (editing) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Button(
                        onClick = {
                            if (saving) return@Button
                            saving = true
                            saveFailed = false
                            val cleanNote = note.trim().ifBlank { null }
                            val onError = {
                                saving = false
                                saveFailed = true
                            }
                            if (toAccount != null) {
                                viewModel.saveTransfer(
                                    existing = null,
                                    fromAccountId = account.id,
                                    amountMinor = amountMinor,
                                    toAccountId = toAccount.id,
                                    toAmountMinor = receivedMinor,
                                    timestamp = timestamp,
                                    note = cleanNote,
                                    onError = onError,
                                    onSaved = onClose,
                                )
                            } else if (category != null) {
                                viewModel.save(
                                    existing = null,
                                    amountMinor = amountMinor,
                                    type = TransactionType.EXPENSE.storageValue,
                                    categoryId = category.id,
                                    accountId = account.id,
                                    timestamp = timestamp,
                                    note = cleanNote,
                                    onError = onError,
                                    onSaved = onClose,
                                )
                            }
                        },
                        enabled = amountMinor > 0 && receivedMinor > 0 && !saving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) { Text("Сохранить") }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    TextButton(onClick = onIncome) { Text("Доход") }
                    TextButton(
                        onClick = {
                            transfer = !transfer
                            destinationId = null
                            editedCurrencyPair = null
                        },
                        enabled = transfer || accounts.size > 1,
                    ) { Text(if (transfer) "Расход" else "Перевод") }
                }
            }
        },
    ) { padding ->
        val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        if (editing) {
            val amountFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                if (activeCalculator == null) {
                    amountFocus.requestFocus()
                    keyboard?.show()
                }
            }
            Column(
                modifier = contentModifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedCard(onClick = back, enabled = !saving && activeCalculator == null, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(account.name, modifier = Modifier.weight(1f, fill = false))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(destinationName, modifier = Modifier.weight(1f, fill = false))
                    }
                }
                AmountField(
                    label = if (crossCurrency) "Списано" else "Сумма",
                    value = amount,
                    currency = fromCurrency,
                    modifier = Modifier.focusRequester(amountFocus),
                    readOnly = activeCalculator != null,
                    onCalculator = if (activeCalculator == null && !saving) ({ openCalculator(CalculatorField.SOURCE) }) else null,
                ) { amount = it }
                if (crossCurrency) {
                    AmountField(
                        label = "Получено",
                        value = receivedText,
                        currency = toCurrency,
                        readOnly = activeCalculator != null,
                        onCalculator = if (activeCalculator == null && !saving) ({ openCalculator(CalculatorField.RECEIVED) }) else null,
                    ) {
                        editedCurrencyPair = currencyPair
                        received = it
                    }
                    Text(
                        transferHint(amountMinor, fromCurrency, receivedMinor, toCurrency, manualReceived),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Заметка") },
                    readOnly = activeCalculator != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TransactionDatePicker(timestamp, onChange = { timestamp = it }, enabled = !saving && activeCalculator == null)
                if (saveFailed) Text("Не удалось сохранить запись. Попробуйте ещё раз.", color = MaterialTheme.colorScheme.error)
            }
        } else {
            val categoryExpenses = if (transfer) null else {
                viewModel.monthExpensesByCategory.collectAsStateWithLifecycle().value
            }
            OperationPicker(
                accounts = accounts,
                categories = categories,
                categoryExpenses = categoryExpenses,
                selectedAccount = account,
                selectedDestination = category?.id?.let { OperationDestination.Category(it) }
                    ?: toAccount?.id?.let { OperationDestination.Account(it) },
                selectingTransfer = transfer,
                onAccount = {
                    accountId = it.id
                    sourceExpanded = false
                },
                onExpandSource = if (sourceExpanded) null else ({ sourceExpanded = true }),
                onPick = { source, destination ->
                    calculatorField = null
                    val target = accounts.firstOrNull { destination is OperationDestination.Account && it.id == destination.id }
                    if (editedCurrencyPair != "${source.currency}/${target?.currency}") editedCurrencyPair = null
                    accountId = source.id
                    sourceExpanded = false
                    destinationId = destination.id
                    transfer = destination is OperationDestination.Account
                    choosing = false
                },
                modifier = contentModifier,
            )
        }
    }
}

private data class AccountDrag(val account: AccountEntity, val position: Offset)

@Composable
private fun OperationPicker(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    categoryExpenses: Map<String, ConvertedTotal>?,
    selectedAccount: AccountEntity?,
    selectedDestination: OperationDestination?,
    selectingTransfer: Boolean,
    onAccount: (AccountEntity) -> Unit,
    onPick: (AccountEntity, OperationDestination) -> Unit,
    modifier: Modifier = Modifier,
    balances: Map<String, Long> = emptyMap(),
    total: ConvertedTotal? = null,
    onTransfer: (() -> Unit)? = null,
    onExpandSource: (() -> Unit)? = null,
) {
    var drag by remember { mutableStateOf<AccountDrag?>(null) }
    val accountBounds = remember { mutableStateMapOf<String, Rect>() }
    val destinationBounds = remember(selectingTransfer) { mutableStateMapOf<OperationDestination, Rect>() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val sourceCollapsed = selectedAccount != null && onExpandSource != null
    val accountsScroll = rememberScrollState()

    val destinations = if (selectingTransfer) {
        accounts.filter { it.id != selectedAccount?.id }.map {
            PickerDestination(OperationDestination.Account(it.id), it.name, it.icon, Currencies.label(it.currency))
        }
    } else {
        categories.map { category ->
            val total = categoryExpenses?.getOrDefault(category.id, ConvertedTotal.ZERO)
            val detail = when {
                total == null -> "—"
                total.isComplete -> formatTotal(total)
                total.baseMinor == 0L -> "— *"
                else -> "${formatTotal(total)} *"
            }
            PickerDestination(OperationDestination.Category(category.id), category.name, category.icon, detail)
        }
    }

    fun destinationAt(sourceId: String, position: Offset): OperationDestination? {
        if (!sourceCollapsed) {
            val account = accounts.firstOrNull { it.id != sourceId && accountBounds[it.id]?.contains(position) == true }
            if (account != null) return OperationDestination.Account(account.id)
        }
        return destinations.firstOrNull { target ->
            target.destination != OperationDestination.Account(sourceId) &&
                destinationBounds[target.destination]?.contains(position) == true
        }?.destination
    }

    val hovered = drag?.let { destinationAt(it.account.id, it.position) }
    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }) {
        Column {
            if (total != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Всего на счетах", style = MaterialTheme.typography.labelLarge)
                        Text(formatTotal(total), style = MaterialTheme.typography.headlineSmall)
                    }
                    if (onTransfer != null) {
                        TextButton(onClick = onTransfer, enabled = accounts.size > 1) { Text("Перевод") }
                    }
                }
                MissingRatesNote(total.missingCurrencies, modifier = Modifier.padding(horizontal = 16.dp))
            }
            if (sourceCollapsed) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(categoryIconFor(selectedAccount.icon), contentDescription = null, modifier = Modifier.size(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Откуда", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(accountTitle(selectedAccount), style = MaterialTheme.typography.bodyLarge)
                    }
                    TextButton(onClick = onExpandSource) { Text("Сменить") }
                }
            } else {
                Text("Откуда", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
                Text(
                    "Перетащите значок на категорию или другой счёт",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(accountsScroll).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    accounts.forEach { account ->
                        key(account.id) {
                            AccountSource(
                                account = account,
                                balance = balances[account.id],
                                selected = account.id == (drag?.account ?: selectedAccount)?.id,
                                highlighted = hovered == OperationDestination.Account(account.id),
                                onPositioned = { accountBounds[account.id] = it },
                                onClick = { onAccount(account) },
                                onDrag = { drag = AccountDrag(account, it) },
                                onDrop = { position ->
                                    drag = null
                                    position?.let { destinationAt(account.id, it) }?.let { onPick(account, it) }
                                },
                            )
                        }
                    }
                }
            }
            Text(
                if (selectingTransfer) "Счёт зачисления" else "Расходы по категориям за месяц",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!selectingTransfer && categoryExpenses != null) {
                    val missingCurrencies = categories.flatMap {
                        categoryExpenses[it.id]?.missingCurrencies.orEmpty()
                    }.toSet()
                    MissingRatesNote(missingCurrencies)
                }
                destinations.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { target ->
                            val highlighted = hovered == target.destination
                            val selected = selectedDestination == target.destination
                            OutlinedCard(
                                onClick = { selectedAccount?.let { onPick(it, target.destination) } },
                                enabled = selectedAccount != null,
                                modifier = Modifier.weight(1f)
                                    .onGloballyPositioned { destinationBounds[target.destination] = it.boundsInRoot() }
                                    .semantics { this.selected = selected },
                                colors = CardDefaults.outlinedCardColors(
                                    containerColor = when {
                                        highlighted -> MaterialTheme.colorScheme.primaryContainer
                                        selected -> MaterialTheme.colorScheme.secondaryContainer
                                        else -> MaterialTheme.colorScheme.surface
                                    },
                                    contentColor = when {
                                        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
                                        selected -> MaterialTheme.colorScheme.onSecondaryContainer
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(categoryIconFor(target.icon), contentDescription = null, modifier = Modifier.size(20.dp))
                                    Column {
                                        Text(target.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(target.detail, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        drag?.let {
            val position = it.position - origin
            Box(
                modifier = Modifier
                    .offset { IntOffset(position.x.roundToInt() - 24.dp.roundToPx(), position.y.roundToInt() - 24.dp.roundToPx()) }
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(categoryIconFor(it.account.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

private data class PickerDestination(
    val destination: OperationDestination,
    val name: String,
    val icon: String,
    val detail: String,
)

@Composable
private fun AccountSource(
    account: AccountEntity,
    balance: Long?,
    selected: Boolean,
    highlighted: Boolean,
    onPositioned: (Rect) -> Unit,
    onClick: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: (Offset?) -> Unit,
) {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val updateDrag by rememberUpdatedState(onDrag)
    val finishDrag by rememberUpdatedState(onDrop)
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.width(124.dp)
            .semantics { this.selected = selected }
            .onGloballyPositioned { onPositioned(it.boundsInRoot()) },
        colors = CardDefaults.outlinedCardColors(
            containerColor = when {
                highlighted -> MaterialTheme.colorScheme.primary
                selected -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surface
            },
            contentColor = when {
                highlighted -> MaterialTheme.colorScheme.onPrimary
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
        ),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier.size(44.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
                    .onGloballyPositioned { coordinates = it }
                    .pointerInput(account.id) {
                        var position = Offset.Zero
                        detectDragGestures(
                            onDragStart = { start ->
                                coordinates?.takeIf { it.isAttached }?.let {
                                    position = it.localToRoot(start)
                                    updateDrag(position)
                                }
                            },
                            onDragEnd = { finishDrag(position) },
                            onDragCancel = { finishDrag(null) },
                        ) { change, _ ->
                            change.consume()
                            coordinates?.takeIf { it.isAttached }?.let {
                                position = it.localToRoot(change.position)
                                updateDrag(position)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(categoryIconFor(account.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(account.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                balance?.let { formatAmount(it, account.currency) } ?: Currencies.label(account.currency),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
