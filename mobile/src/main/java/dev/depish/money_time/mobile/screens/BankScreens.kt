package dev.depish.money_time.mobile.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.bank.AmountAnchor
import dev.depish.money_time.bank.BankRuleEntity
import dev.depish.money_time.bank.CardSource
import dev.depish.money_time.bank.NotificationParser
import dev.depish.money_time.bank.NotificationText
import dev.depish.money_time.bank.ParseRule
import dev.depish.money_time.bank.ParsedOperation
import dev.depish.money_time.bank.SignMode
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatRelativeTime
import dev.depish.money_time.mobile.bank.BankNotificationListener
import dev.depish.money_time.mobile.components.accountTitle
import dev.depish.money_time.mobile.recurring.RecurringReminders
import dev.depish.money_time.mobile.viewmodel.BankViewModel
import dev.depish.money_time.mobile.viewmodel.DraftUi
import dev.depish.money_time.mobile.viewmodel.RuleCheck

// --- settings ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BankSettingsScreen(
    viewModel: BankViewModel,
    accounts: List<AccountEntity>,
    onAddRule: () -> Unit,
    onEditRule: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    // Apps whose latest notification was hidden: once one comes through in full, the problem is
    // solved and the warning goes.
    val hiddenApps = viewModel.captured.collectAsStateWithLifecycle().value
        .groupBy { it.packageName }
        .mapNotNull { (_, notifications) -> notifications.maxBy { it.postedAt }.takeIf { it.hidden }?.appLabel }
    var accessGranted by remember { mutableStateOf(BankNotificationListener.isEnabled(context)) }
    // Coming back from the system settings: did the user turn it on?
    LifecycleResumeEffect(Unit) {
        accessGranted = BankNotificationListener.isEnabled(context)
        onPauseOrDispose {}
    }
    // The drafts arrive as notifications of our own.
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(accessGranted) {
        if (accessGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !RecurringReminders.canNotify(context)) {
            askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Уведомления банков") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "Приложение читает уведомления банка об оплате и готовит черновик записи: " +
                    "сумма и счёт уже заполнены, остаётся выбрать категорию — прямо в уведомлении, " +
                    "в том числе на часах. Всё обрабатывается на телефоне, в интернет ничего не уходит.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )

            if (accessGranted) {
                ListItem(
                    headlineContent = { Text("Доступ к уведомлениям включён") },
                    supportingContent = { Text("Отключить можно в настройках Android") },
                    leadingContent = { Icon(Icons.Filled.Check, contentDescription = null) },
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                )
            } else {
                Button(
                    onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) {
                    Text("Разрешить доступ к уведомлениям")
                }
                Text(
                    text = "В открывшемся списке найдите money-time и включите его.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            if (accessGranted && hiddenApps.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Android скрывает уведомления: ${hiddenApps.joinToString()}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            "Система приняла что-то в них за код подтверждения — обычно остаток вида " +
                                "«Остаток:3297.54» — и не показывает их другим приложениям. Чтобы это " +
                                "исправить, отключите в настройках Android «Расширенные уведомления» " +
                                "(Настройки → Уведомления), или в приложении банка уберите остаток из " +
                                "push-уведомлений, если это можно.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            SectionTitle("Шаблоны")
            if (rules.isEmpty()) {
                Hint(
                    "Шаблон объясняет приложению, где в уведомлении сумма и карта. Создаётся по " +
                        "настоящему уведомлению: оплатите что-нибудь картой, затем нажмите «Добавить шаблон».",
                )
            }
            rules.forEach { rule ->
                ListItem(
                    headlineContent = { Text(rule.appLabel) },
                    supportingContent = { Text(ruleSummary(rule.rule)) },
                    trailingContent = {
                        Switch(checked = rule.enabled, onCheckedChange = { viewModel.setRuleEnabled(rule, it) })
                    },
                    modifier = Modifier.clickable { onEditRule(rule.id) },
                )
            }
            OutlinedButton(
                onClick = onAddRule,
                enabled = accessGranted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("Добавить шаблон", modifier = Modifier.padding(start = 8.dp))
            }

            if (cards.isNotEmpty()) {
                SectionTitle("Карты")
                Hint("Счёт запоминается, когда запись из черновика впервые сохраняется. Здесь его можно поменять.")
                cards.forEach { card -> CardRow(card.cardKey, card.account, accounts, viewModel) }
            }
        }
    }
}

@Composable
private fun CardRow(cardKey: String, account: AccountEntity?, accounts: List<AccountEntity>, viewModel: BankViewModel) {
    var menu by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(if (cardKey.all(Char::isDigit)) "Карта ···· $cardKey" else cardKey) },
            supportingContent = { Text(account?.let(::accountTitle) ?: "Счёт не выбран") },
            modifier = Modifier.clickable { menu = true },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            accounts.forEach { option ->
                DropdownMenuItem(
                    text = { Text(accountTitle(option)) },
                    onClick = {
                        viewModel.bindCard(cardKey, option.id)
                        menu = false
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Забыть карту") },
                onClick = {
                    viewModel.unbindCard(cardKey)
                    menu = false
                },
            )
        }
    }
}

// --- picking a notification to build a rule from ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CapturedPickerScreen(
    viewModel: BankViewModel,
    onPick: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Hidden ones have no text to build a rule from; the settings explain them.
    val captured = viewModel.captured.collectAsStateWithLifecycle().value.filterNot { it.hidden }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Выберите уведомление") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )
        },
    ) { innerPadding ->
        if (captured.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Здесь появятся последние уведомления, в которых есть сумма. " +
                        "Оплатите что-нибудь картой и вернитесь сюда.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        LazyColumn(contentPadding = PaddingValues(top = innerPadding.calculateTopPadding(), bottom = 24.dp)) {
            item {
                Hint("Уведомления с суммами за последние две недели. Выберите уведомление о покупке.")
            }
            items(captured, key = { it.id }) { notification ->
                ListItem(
                    overlineContent = {
                        Text("${notification.appLabel} · ${formatRelativeTime(notification.postedAt)}")
                    },
                    headlineContent = { Text(notification.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(notification.body, maxLines = 4, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.clickable { onPick(notification.id) },
                )
                HorizontalDivider()
            }
        }
    }
}

// --- building a rule from an example ---

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RuleEditorScreen(
    viewModel: BankViewModel,
    /** Edit this rule... */
    ruleId: String?,
    /** ...or build a new one from this notification. */
    capturedId: Long?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var existing by remember { mutableStateOf<BankRuleEntity?>(null) }
    var sample by remember { mutableStateOf<NotificationText?>(null) }
    var packageName by remember { mutableStateOf("") }
    var appLabel by remember { mutableStateOf("") }
    var rule by remember { mutableStateOf<ParseRule?>(null) }

    LaunchedEffect(ruleId, capturedId) {
        if (ruleId != null) {
            val loaded = viewModel.loadRule(ruleId) ?: return@LaunchedEffect onClose()
            existing = loaded
            sample = BankViewModel.sampleOf(loaded)
            packageName = loaded.packageName
            appLabel = loaded.appLabel
            rule = loaded.rule
        } else if (capturedId != null) {
            val notification = viewModel.loadCaptured(capturedId) ?: return@LaunchedEffect onClose()
            sample = notification.text
            packageName = notification.packageName
            appLabel = notification.appLabel
            rule = NotificationParser.suggest(notification.text)
        }
    }

    var checks by remember { mutableStateOf<List<RuleCheck>>(emptyList()) }
    LaunchedEffect(rule, packageName) {
        val current = rule ?: return@LaunchedEffect
        if (packageName.isNotEmpty()) checks = viewModel.check(packageName, current)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(if (existing == null) "Новый шаблон" else "Шаблон") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    existing?.let { saved ->
                        IconButton(onClick = {
                            viewModel.deleteRule(saved.id)
                            onClose()
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Удалить шаблон")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val text = sample
        val current = rule
        if (text == null || current == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(32.dp), contentAlignment = Alignment.Center) {
                if (text != null) Text("В этом уведомлении нет суммы с валютой", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        val located = NotificationParser.locate(current, text)
        val parsed = NotificationParser.parse(current, text)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Приложение разметило уведомление само. Проверьте, что подсвечено верно, и исправьте, если нет.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(16.dp)) {
                    Text(appLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(highlighted(text, located), style = MaterialTheme.typography.bodyLarge)
                }
            }

            // 1. The amount.
            Column {
                FieldTitle("Сумма")
                val amounts = NotificationParser.amounts(text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    amounts.forEach { span ->
                        val anchor = NotificationParser.anchorFor(span)
                        FilterChip(
                            selected = located.amount?.range == span.range,
                            onClick = {
                                rule = current.copy(
                                    amountAnchor = anchor,
                                    amountLabel = if (anchor == AmountAnchor.LABEL) NotificationParser.lastWord(span.before) else "",
                                    signMode = when {
                                        span.sign != 0 -> SignMode.BY_SIGN
                                        current.signMode == SignMode.BY_SIGN -> SignMode.EXPENSE
                                        else -> current.signMode
                                    },
                                )
                            },
                            label = { Text(amountChipLabel(text, span)) },
                        )
                    }
                }
                val amount = located.amount
                if (amount != null && amount.before.isNotBlank()) {
                    val word = NotificationParser.lastWord(amount.before)
                    Text(
                        "Что стоит перед суммой?",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    )
                    Segments(
                        options = listOf(
                            AmountAnchor.LABEL to "Всегда «$word»",
                            AmountAnchor.AFTER_MERCHANT to "Название магазина",
                        ),
                        selected = current.amountAnchor,
                        onSelect = {
                            rule = current.copy(amountAnchor = it, amountLabel = if (it == AmountAnchor.LABEL) word else "")
                        },
                    )
                }
            }

            // 2. The card.
            Column {
                FieldTitle("Карта")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NotificationParser.cards(text).forEach { card ->
                        val label = NotificationParser.lastWord(card.before)
                        FilterChip(
                            selected = current.cardSource == CardSource.LABEL && located.card == card.range,
                            onClick = { rule = current.copy(cardSource = CardSource.LABEL, cardLabel = label) },
                            label = { Text(listOf(label, text.full.substring(card.range.first, card.range.last + 1)).filter { it.isNotBlank() }.joinToString(" ")) },
                        )
                    }
                    if (text.title.isNotBlank()) {
                        FilterChip(
                            selected = current.cardSource == CardSource.TITLE,
                            onClick = { rule = current.copy(cardSource = CardSource.TITLE) },
                            label = { Text("Заголовок: ${text.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                    FilterChip(
                        selected = current.cardSource == CardSource.NONE,
                        onClick = { rule = current.copy(cardSource = CardSource.NONE) },
                        label = { Text("Не указана") },
                    )
                }
                Text(
                    "По карте выбирается счёт. Без карты счёт придётся выбирать каждый раз.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            // 3. Expense or income.
            Column {
                FieldTitle("Тип операции")
                Segments(
                    options = listOf(SignMode.BY_SIGN to "По знаку", SignMode.EXPENSE to "Расход", SignMode.INCOME to "Доход"),
                    selected = current.signMode,
                    onSelect = { rule = current.copy(signMode = it) },
                )
                if (current.signMode == SignMode.BY_SIGN) {
                    Text(
                        "«−» — расход, «+» — доход. Подходит, если банк присылает и покупки, и пополнения.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            // 4. Required words.
            Column {
                FieldTitle("Обязательные слова")
                Text(
                    "Уведомление без этих слов пропускается — например, отказ в оплате.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NotificationParser.words(text).forEach { word ->
                        val required = current.requiredWords.any { it.equals(word, ignoreCase = true) }
                        FilterChip(
                            selected = required,
                            onClick = {
                                rule = current.copy(
                                    requiredWords = if (required) {
                                        current.requiredWords.filterNot { it.equals(word, ignoreCase = true) }
                                    } else {
                                        current.requiredWords + word
                                    },
                                )
                            },
                            label = { Text(word) },
                        )
                    }
                }
            }

            // 5. What comes out.
            Column {
                FieldTitle("Результат")
                Text(
                    parsed?.let(::describe) ?: "Не получается прочитать уведомление — проверьте сумму",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (parsed == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                val others = checks.filter { it.notification.text.full != text.full }
                if (others.isNotEmpty()) {
                    val ok = others.count { it.result != null }
                    Text(
                        "Другие уведомления «$appLabel»: подходит $ok из ${others.size}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    )
                    others.take(6).forEach { check ->
                        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 2.dp)) {
                            Icon(
                                if (check.result != null) Icons.Filled.Check else Icons.Filled.Close,
                                contentDescription = null,
                                tint = if (check.result != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            )
                            Text(
                                check.result?.let(::describe) ?: check.notification.body.lines().firstOrNull().orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    Text(
                        "Не подходят обычно уведомления не о покупках — так и должно быть.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = {
                    val entity = (existing ?: BankRuleEntity(
                        packageName = packageName,
                        appLabel = appLabel,
                        amountAnchor = "",
                        amountLabel = "",
                        cardSource = "",
                        cardLabel = "",
                        signMode = "",
                        requiredWords = "",
                        sampleTitle = text.title,
                        sampleBody = text.body,
                    )).withRule(current)
                    viewModel.saveRule(entity, onClose)
                },
                enabled = parsed != null,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            ) {
                Text("Сохранить шаблон")
            }
        }
    }
}

/** The sample with the amount, card and merchant the rule finds marked in it. */
@Composable
private fun highlighted(text: NotificationText, located: NotificationParser.Located): AnnotatedString {
    val amountStyle = SpanStyle(background = MaterialTheme.colorScheme.primaryContainer, fontWeight = FontWeight.Bold)
    val cardStyle = SpanStyle(background = MaterialTheme.colorScheme.tertiaryContainer)
    val merchantStyle = SpanStyle(background = MaterialTheme.colorScheme.secondaryContainer)
    val titleEnd = text.full.indexOf('\n').takeIf { it >= 0 } ?: text.full.length
    return buildAnnotatedString {
        append(text.full)
        if (text.title.isNotBlank()) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), 0, titleEnd)
        located.merchant?.let { addStyle(merchantStyle, it.first, it.last + 1) }
        located.card?.let { if (it.first >= 0) addStyle(cardStyle, it.first, it.last + 1) }
        located.amount?.let { addStyle(amountStyle, it.range.first, it.range.last + 1) }
    }
}

private fun amountChipLabel(text: NotificationText, span: dev.depish.money_time.bank.AmountSpan): String {
    val value = text.full.substring(span.range.first, span.range.last + 1).trim()
    return when (NotificationParser.anchorFor(span)) {
        AmountAnchor.LINE_START -> value
        AmountAnchor.LABEL -> "${NotificationParser.lastWord(span.before)} $value"
        AmountAnchor.AFTER_MERCHANT -> "… $value"
    }
}

private fun describe(operation: ParsedOperation): String {
    val income = operation.type == TransactionType.INCOME.storageValue
    return listOfNotNull(
        (if (income) "Доход " else "Расход ") + formatAmount(operation.amountMinor, operation.currency ?: Currencies.BASE),
        operation.cardKey?.let { if (it.all(Char::isDigit)) "карта $it" else it },
        operation.merchant,
    ).joinToString(" · ")
}

private fun ruleSummary(rule: ParseRule): String = listOfNotNull(
    when (rule.amountAnchor) {
        AmountAnchor.LABEL -> "сумма после «${rule.amountLabel}»"
        AmountAnchor.LINE_START -> "сумма в начале строки"
        AmountAnchor.AFTER_MERCHANT -> "сумма после магазина"
    },
    when (rule.cardSource) {
        CardSource.LABEL -> "карта после «${rule.cardLabel}»"
        CardSource.TITLE -> "карта в заголовке"
        CardSource.NONE -> null
    },
    when (rule.signMode) {
        SignMode.BY_SIGN -> "тип по знаку"
        SignMode.EXPENSE -> "расходы"
        SignMode.INCOME -> "доходы"
    },
    rule.requiredWords.takeIf { it.isNotEmpty() }?.joinToString(prefix = "нужно: ") { "«$it»" },
).joinToString(" · ").replaceFirstChar { it.uppercase() }

@Composable
private fun <T> Segments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = selected == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun FieldTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

// --- drafts, on top of the journal ---

/** Payments read from bank notifications, waiting for a category or a dismissal. */
@Composable
fun BankDraftsCard(
    drafts: List<DraftUi>,
    onBook: (DraftUi) -> Unit,
    onDismiss: (DraftUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Text(
            text = "Из уведомлений банка",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        )
        drafts.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            val draft = item.draft
            Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = draft.merchant
                                ?: draft.cardKey?.let { if (it.all(Char::isDigit)) "Карта ···· $it" else it }
                                ?: "Оплата картой",
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOfNotNull(
                                formatRelativeTime(draft.postedAt),
                                item.account?.name ?: "счёт не выбран",
                                "похоже, уже записано".takeIf { draft.duplicateOfId != null },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        text = (if (item.isIncome) "+" else "−") + formatAmount(draft.amountMinor, item.currency),
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onDismiss(item) },
                        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
                    ) { Text("Отклонить") }
                    Button(onClick = { onBook(item) }) { Text("Записать") }
                }
            }
        }
    }
}
