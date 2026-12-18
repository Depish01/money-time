package dev.depish.money_time.mobile.screens

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.formatDateTime
import dev.depish.money_time.rates.ExchangeRateEntity
import dev.depish.money_time.mobile.components.accountTitle
import dev.depish.money_time.mobile.viewmodel.SettingsViewModel
import dev.depish.money_time.mobile.viewmodel.PendingRestore
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenCategories: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenBank: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val versionName = remember(context) {
        val packageManager = context.packageManager
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(context.packageName, 0)
        }
        packageInfo.versionName
    }
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val pendingRestore by viewModel.pendingRestore.collectAsStateWithLifecycle()
    val rates by viewModel.rates.collectAsStateWithLifecycle()
    val refreshingRates by viewModel.refreshingRates.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val watchAccount by viewModel.watchAccount.collectAsStateWithLifecycle()
    var choosingWatchAccount by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    // A null Uri means the user backed out of the system file dialog: nothing to do, nothing to say.
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { viewModel.exportCsv(resolver, it) }
    }
    val saveBackup =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            uri?.let { viewModel.saveBackup(resolver, it) }
        }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.readBackup(resolver, it) }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Настройки") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            if (busy || refreshingRates) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            SectionHeader("Справочники")
            SettingsItem(
                icon = Icons.Filled.Category,
                title = "Категории",
                description = "Добавить, переименовать, поменять порядок на кольце часов",
                enabled = true,
                onClick = onOpenCategories,
            )
            SettingsItem(
                icon = Icons.Filled.Autorenew,
                title = "Регулярные платежи",
                description = "Аренда, подписки, зарплата: напоминание в день платежа",
                enabled = true,
                onClick = onOpenRecurring,
            )
            SettingsItem(
                icon = Icons.Filled.NotificationsActive,
                title = "Уведомления банков",
                description = "Черновики записей из уведомлений об оплате картой",
                enabled = true,
                onClick = onOpenBank,
            )

            SectionHeader("Часы")
            SettingsItem(
                icon = Icons.Filled.Watch,
                title = "Счёт для трат с часов",
                description = watchAccount?.let(::accountTitle) ?: "Нет активных счетов",
                enabled = accounts.size > 1,
                onClick = { choosingWatchAccount = true },
            )

            SectionHeader("Курсы валют")
            SettingsItem(
                icon = Icons.Filled.CurrencyExchange,
                title = "Курсы НБРБ",
                description = ratesDescription(rates),
                enabled = !refreshingRates,
                onClick = viewModel::refreshRates,
                trailing = { Icon(Icons.Filled.Refresh, contentDescription = "Обновить курсы") },
            )
            Text(
                text = "По ним итоги и статистика пересчитываются в белорусские рубли. " +
                    "Пересчитанные суммы помечены «≈». Курсы обновляются сами при запуске приложения.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            SectionHeader("Данные")
            SettingsItem(
                icon = Icons.Filled.TableChart,
                title = "Экспорт в CSV",
                description = "Таблица для Excel или Google Таблиц",
                enabled = !busy,
                onClick = { exportCsv.launch("money-time-${LocalDate.now()}.csv") },
            )
            SettingsItem(
                icon = Icons.Filled.Backup,
                title = "Сохранить резервную копию",
                description = "Файл со всеми счетами, записями и категориями",
                enabled = !busy,
                onClick = { saveBackup.launch("money-time-backup-${LocalDate.now()}.json") },
            )
            SettingsItem(
                icon = Icons.Filled.Restore,
                title = "Восстановить из копии",
                description = "Копия объединится с текущими данными, ничего не удалится",
                enabled = !busy,
                // Any type: cloud drives and messengers often label a .json file as binary or text.
                onClick = { openBackup.launch(arrayOf("*/*")) },
            )

            Text(
                text = "Если на телефоне включено резервное копирование Google, Android дополнительно " +
                    "сохраняет данные приложения сам. Своя копия нужна, чтобы держать файл под рукой " +
                    "и восстанавливать данные когда угодно.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            ListItem(
                headlineContent = { Text("Версия приложения") },
                trailingContent = { Text(versionName ?: "—") },
            )
        }
    }

    if (choosingWatchAccount) {
        AlertDialog(
            onDismissRequest = { choosingWatchAccount = false },
            title = { Text("Счёт для трат с часов") },
            text = {
                Column {
                    Text(
                        "На него записываются расходы, введённые на часах. Для отдельной траты " +
                            "счёт можно сменить прямо на часах, нажав на его название.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    accounts.forEach { account ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setWatchAccount(account.id)
                                    choosingWatchAccount = false
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            RadioButton(selected = account.id == watchAccount?.id, onClick = null)
                            Text(accountTitle(account), modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choosingWatchAccount = false }) { Text("Закрыть") }
            },
        )
    }

    pendingRestore?.let { pending ->
        RestoreConfirmation(
            pending = pending,
            onConfirm = viewModel::confirmRestore,
            onDismiss = viewModel::dismissRestore,
        )
    }
}

@Composable
private fun RestoreConfirmation(pending: PendingRestore, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val plan = pending.plan
    val changes = buildList {
        if (plan.transactionsAdded > 0) add("Добавится записей: ${plan.transactionsAdded}")
        if (plan.transactionsUpdated > 0) add("Обновится записей: ${plan.transactionsUpdated}")
        if (plan.categoriesAdded > 0) add("Добавится категорий: ${plan.categoriesAdded}")
        if (plan.categoriesUpdated > 0) add("Обновится категорий: ${plan.categoriesUpdated}")
        if (plan.accountsAdded > 0) add("Добавится счетов: ${plan.accountsAdded}")
        if (plan.accountsUpdated > 0) add("Обновится счетов: ${plan.accountsUpdated}")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Восстановить из копии?") },
        text = {
            Text(
                "Копия от ${formatDateTime(pending.contents.exportedAt)}, записей в ней: " +
                    "${pending.liveTransactionCount}.\n\n" +
                    changes.joinToString(separator = "\n") +
                    "\n\nЗаписи, которых нет в копии, останутся. Если запись есть и там и тут, " +
                    "сохранится более поздняя правка.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Восстановить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SettingsItem(
    icon: ImageVector,
    title: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        trailingContent = trailing,
    )
}

/** "На 20.11.2026: $ 3,2405 · € 3,5120 · 100 ₽ 3,4810", or why there is nothing to show. */
private fun ratesDescription(rates: List<ExchangeRateEntity>): String {
    if (rates.isEmpty()) return "Ещё не загружены. Нажмите, чтобы загрузить"
    val date = rates.maxOf { it.date }.split('-').reversed().joinToString(".")
    val shown = rates.take(3).joinToString(" · ") { rate ->
        val units = if (rate.scale == 1) "" else "${rate.scale} "
        "$units${Currencies.label(rate.currency)} ${rate.rate.replace('.', ',')}"
    }
    return "На $date: $shown"
}
