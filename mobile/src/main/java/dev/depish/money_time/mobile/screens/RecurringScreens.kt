package dev.depish.money_time.mobile.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatAmountInput
import dev.depish.money_time.format.formatDueDate
import dev.depish.money_time.format.formatRepeat
import dev.depish.money_time.format.parseAmountMinor
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.mobile.components.AccountPicker
import dev.depish.money_time.mobile.components.AmountField
import dev.depish.money_time.mobile.components.CategoryChips
import dev.depish.money_time.mobile.recurring.RecurringReminders
import dev.depish.money_time.mobile.theme.moneyColors
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import dev.depish.money_time.mobile.viewmodel.RecurringUi
import dev.depish.money_time.mobile.viewmodel.RecurringViewModel
import dev.depish.money_time.recurring.RecurringPaymentEntity
import dev.depish.money_time.recurring.RepeatUnit
import java.time.LocalDate
import java.time.ZoneOffset

private val EXPENSE = TransactionType.EXPENSE.storageValue
private val INCOME = TransactionType.INCOME.storageValue

// --- list ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringListScreen(
    viewModel: RecurringViewModel,
    onEdit: (id: String?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.list.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Регулярные платежи") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onEdit(null) }) {
                Icon(Icons.Filled.Add, contentDescription = "Добавить платёж")
            }
        },
    ) { innerPadding ->
        if (state.loaded && state.payments.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Аренда, связь, подписки, зарплата — всё, что повторяется. " +
                        "В день платежа придёт напоминание: отметить оплату или пропустить.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // Room for the FAB under the last row.
            contentPadding = PaddingValues(top = innerPadding.calculateTopPadding(), bottom = 96.dp),
        ) {
            items(state.payments, key = { it.payment.id }) { item ->
                RecurringRow(item, state.today, onClick = { onEdit(item.payment.id) })
            }
        }
    }
}

@Composable
private fun RecurringRow(item: RecurringUi, today: LocalDate, onClick: () -> Unit) {
    val payment = item.payment
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        leadingContent = { CategoryBadge(item.category?.icon.orEmpty()) },
        headlineContent = { Text(payment.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(formatRepeat(payment.repeatUnit, payment.nextDue))
                Text(
                    text = when {
                        payment.nextDue == today -> if (item.isIncome) "Поступление сегодня" else "Платёж сегодня"
                        item.isDue -> "Ждёт с ${formatDueDate(payment.nextDue, today)}"
                        else -> "Следующий: ${formatDueDate(payment.nextDue, today)}"
                    },
                    color = if (item.isDue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = { SignedAmount(item) },
    )
}

@Composable
private fun CategoryBadge(icon: String) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = categoryIconFor(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SignedAmount(item: RecurringUi) {
    if (!item.payment.hasFixedAmount) {
        Text(
            text = "сумма разная",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
        )
        return
    }
    Text(
        text = (if (item.isIncome) "+" else "−") + formatAmount(item.payment.amountMinor, item.currency),
        color = if (item.isIncome) MaterialTheme.moneyColors.income else MaterialTheme.moneyColors.expense,
        fontWeight = FontWeight.Medium,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
    )
}

// --- due payments, on top of the journal ---

/**
 * The payments waiting for a decision. "Оплачено" books the usual amount, "Изменить" opens the
 * record editor prefilled (another amount this time), "Пропустить" moves on without a record. A
 * payment without a fixed amount has only "Ввести сумму", the editor again.
 */
@Composable
fun DuePaymentsCard(
    due: List<RecurringUi>,
    today: LocalDate,
    onPay: (RecurringUi) -> Unit,
    onEdit: (RecurringUi) -> Unit,
    onSkip: (RecurringUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Text(
            text = "Ожидают оплаты",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        )
        due.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = item.payment.title,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = formatDueDate(item.payment.nextDue, today).replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    Box(modifier = Modifier.padding(end = 8.dp)) { SignedAmount(item) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { onSkip(item) }) { Text("Пропустить") }
                    // Filled, not tonal: a tonal button is the card's own colour and reads as plain text.
                    if (item.payment.hasFixedAmount) {
                        TextButton(onClick = { onEdit(item) }) { Text("Изменить") }
                        Button(onClick = { onPay(item) }) {
                            Text(if (item.isIncome) "Получено" else "Оплачено")
                        }
                    } else {
                        // No usual amount to book: straight to the editor to type this month's.
                        Button(onClick = { onEdit(item) }) { Text("Ввести сумму") }
                    }
                }
            }
        }
    }
}

// --- editor ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringEditorScreen(
    viewModel: RecurringViewModel,
    financeViewModel: MobileFinanceViewModel,
    paymentId: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expenseCategories by financeViewModel.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by financeViewModel.incomeCategories.collectAsStateWithLifecycle()
    val activeAccounts by financeViewModel.accounts.collectAsStateWithLifecycle()
    val allAccounts by financeViewModel.allAccounts.collectAsStateWithLifecycle()
    val defaultAccountId by financeViewModel.defaultAccountId.collectAsStateWithLifecycle()

    var existing by remember(paymentId) { mutableStateOf<RecurringPaymentEntity?>(null) }
    var loaded by remember(paymentId) { mutableStateOf(paymentId == null) }
    var type by remember(paymentId) { mutableStateOf(EXPENSE) }
    var title by remember(paymentId) { mutableStateOf("") }
    var amountText by remember(paymentId) { mutableStateOf("") }
    var categoryId by remember(paymentId) { mutableStateOf<String?>(null) }
    var accountId by remember(paymentId) { mutableStateOf<String?>(null) }
    var repeat by remember(paymentId) { mutableStateOf(RepeatUnit.MONTH) }
    var nextDate by remember(paymentId) { mutableStateOf(LocalDate.now()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(paymentId) {
        if (paymentId == null) return@LaunchedEffect
        val payment = viewModel.load(paymentId)
        if (payment == null) {
            onClose()
            return@LaunchedEffect
        }
        existing = payment
        type = payment.type
        title = payment.title
        amountText = if (payment.hasFixedAmount) formatAmountInput(payment.amountMinor) else ""
        categoryId = payment.categoryId
        accountId = payment.accountId
        repeat = payment.repeatUnit
        nextDate = payment.nextDue
        loaded = true
    }
    LaunchedEffect(defaultAccountId, loaded) {
        if (paymentId == null && accountId == null) accountId = defaultAccountId
    }

    // Asked on the first save: the reminder is the point of the feature, but the screen works without it.
    val context = LocalContext.current
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    val account: AccountEntity? = allAccounts.firstOrNull { it.id == accountId }
    val accountChoices = if (account != null && account.deleted) activeAccounts + account else activeAccounts
    val amountMinor = parseAmountMinor(amountText) ?: 0L
    // The amount may stay empty: then the payment only reminds, and the amount is typed in each time.
    val canSave = loaded && title.isNotBlank() && categoryId != null && account != null

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(if (paymentId == null) "Новый платёж" else "Регулярный платёж") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (existing != null) {
                        IconButton(onClick = { confirmDelete = true }) {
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
            val types = listOf(EXPENSE to "Расход", INCOME to "Доход")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                types.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = type == value,
                        onClick = {
                            if (type != value) {
                                type = value
                                categoryId = null
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = types.size),
                    ) { Text(label) }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Название") },
                placeholder = { Text(if (type == EXPENSE) "Например, интернет" else "Например, зарплата") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            AccountPicker(
                label = "Счёт",
                accounts = accountChoices,
                selected = account,
                onSelect = { accountId = it.id },
            )
            Column {
                AmountField(
                    label = "Сумма",
                    value = amountText,
                    currency = account?.currency ?: Currencies.BASE,
                    onValueChange = { amountText = it },
                )
                Text(
                    text = if (amountMinor > 0L) {
                        "Оплату этой суммы можно будет отметить прямо в уведомлении"
                    } else {
                        "Можно оставить пустой, если сумма каждый раз разная, как у коммуналки: " +
                            "придёт напоминание, а сумму введёте при оплате"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                )
            }

            Column {
                FieldLabel("Категория")
                CategoryChips(
                    categories = if (type == EXPENSE) expenseCategories else incomeCategories,
                    selectedId = categoryId,
                    onSelect = { categoryId = it },
                )
            }

            Column {
                FieldLabel("Повторять")
                val units = listOf(RepeatUnit.WEEK to "Неделя", RepeatUnit.MONTH to "Месяц", RepeatUnit.YEAR to "Год")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    units.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = repeat == value,
                            onClick = { repeat = value },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = units.size),
                        ) { Text(label) }
                    }
                }
            }

            Column {
                FieldLabel(if (existing == null) "Первый платёж" else "Следующий платёж")
                OutlinedButton(onClick = { showDatePicker = true }) {
                    Text(formatDueDate(nextDate).replaceFirstChar { it.uppercase() })
                }
                Text(
                    text = formatRepeat(repeat, nextDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }

            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !RecurringReminders.canNotify(context)) {
                        askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.save(
                        existing = existing,
                        title = title.trim(),
                        amountMinor = amountMinor,
                        type = type,
                        categoryId = categoryId ?: return@Button,
                        accountId = account?.id ?: return@Button,
                        repeat = repeat,
                        nextDate = nextDate,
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
        val state = rememberDatePickerState(
            initialSelectedDateMillis = nextDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        nextDate = java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Отмена") } },
        ) {
            DatePicker(state = state)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить платёж?") },
            text = { Text("Напоминаний больше не будет. Уже сделанные записи останутся в журнале.") },
            confirmButton = {
                TextButton(onClick = {
                    existing?.let { viewModel.delete(it.id) }
                    confirmDelete = false
                    onClose()
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}
