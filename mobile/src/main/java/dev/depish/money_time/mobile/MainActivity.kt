package dev.depish.money_time.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.mobile.screens.AccountEditorScreen
import dev.depish.money_time.mobile.screens.AccountsScreen
import dev.depish.money_time.mobile.screens.AccountsEntryScreen
import dev.depish.money_time.mobile.screens.BankDraftsCard
import dev.depish.money_time.mobile.screens.BankSettingsScreen
import dev.depish.money_time.mobile.screens.CalendarScreen
import dev.depish.money_time.mobile.screens.CapturedPickerScreen
import dev.depish.money_time.mobile.screens.CategoriesSettingsScreen
import dev.depish.money_time.mobile.screens.CategoryEditorScreen
import dev.depish.money_time.mobile.screens.DuePaymentsCard
import dev.depish.money_time.mobile.screens.JournalScreen
import dev.depish.money_time.mobile.screens.RecurringEditorScreen
import dev.depish.money_time.mobile.screens.RecurringListScreen
import dev.depish.money_time.mobile.screens.RuleEditorScreen
import dev.depish.money_time.mobile.screens.SettingsScreen
import dev.depish.money_time.mobile.screens.QuickExpenseScreen
import dev.depish.money_time.mobile.screens.OperationDestination
import dev.depish.money_time.mobile.screens.StatsScreen
import dev.depish.money_time.mobile.screens.TransactionEditorScreen
import dev.depish.money_time.mobile.theme.MoneyTimeTheme
import dev.depish.money_time.mobile.viewmodel.AccountsViewModel
import dev.depish.money_time.mobile.viewmodel.AccountsViewModelFactory
import dev.depish.money_time.mobile.viewmodel.BankViewModel
import dev.depish.money_time.mobile.viewmodel.BankViewModelFactory
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModelFactory
import dev.depish.money_time.mobile.viewmodel.RecurringViewModel
import dev.depish.money_time.mobile.viewmodel.RecurringViewModelFactory
import dev.depish.money_time.mobile.viewmodel.SettingsViewModel
import dev.depish.money_time.mobile.viewmodel.SettingsViewModelFactory
import kotlinx.coroutines.launch

private enum class Tab(val label: String) {
    Journal("Журнал"),
    Accounts("Счета"),
    Stats("Статистика"),
}

/** Return target for the journal filter when it was opened from the calendar page. */
private const val RETURN_CALENDAR = "calendar"

/** A screen opened above the tabs. They stack: Settings → Categories → one category. */
private sealed interface Page {
    /**
     * Null [id] opens the editor on a new record of [type]; with [recurringId] that new record pays
     * occurrence [recurringIndex] of a recurring payment.
     */
    data class Transaction(
        val id: String?,
        val type: String,
        val recurringId: String? = null,
        val recurringIndex: Int = -1,
        /** A new record booking this draft from a bank notification. */
        val draftId: String? = null,
    ) : Page

    data class Account(val id: String?) : Page

    data class QuickOperation(
        val sourceId: String? = null,
        val destination: OperationDestination? = null,
        val transfer: Boolean = false,
    ) : Page

    data object ManageAccounts : Page

    /** Null [id] creates a new category of [type]. */
    data class Category(val id: String?, val type: String) : Page

    data object Categories : Page

    data object Calendar : Page

    data object Settings : Page

    data object RecurringList : Page

    /** Null [id] creates a new recurring payment. */
    data class Recurring(val id: String?) : Page

    data object BankSettings : Page

    data object BankCaptured : Page

    /** Edits rule [ruleId], or builds a new one from captured notification [capturedId]. */
    data class BankRule(val ruleId: String?, val capturedId: Long?) : Page
}

/**
 * The stack survives the activity being recreated. That matters beyond rotation: the settings
 * launch the system file picker, and a picked file is delivered to a launcher on that page — if the
 * page were gone after recreation, the result would be dropped.
 */
private val PageStackSaver: Saver<List<Page>, Any> = Saver(
    save = { pages ->
        ArrayList(
            pages.map { page ->
                when (page) {
                    is Page.Transaction ->
                        "tx|${page.id.orEmpty()}|${page.type}|${page.recurringId.orEmpty()}|${page.recurringIndex}|" +
                            page.draftId.orEmpty()
                    is Page.Account -> "acc|${page.id.orEmpty()}"
                    is Page.QuickOperation -> "quick|${page.sourceId.orEmpty()}|${page.destination?.id.orEmpty()}|${page.transfer}"
                    Page.ManageAccounts -> "manage-accounts"
                    is Page.Category -> "cat|${page.id.orEmpty()}|${page.type}"
                    Page.Categories -> "cats"
                    Page.Calendar -> "calendar"
                    Page.Settings -> "settings"
                    Page.RecurringList -> "recurring"
                    is Page.Recurring -> "rec|${page.id.orEmpty()}"
                    Page.BankSettings -> "bank"
                    Page.BankCaptured -> "captured"
                    is Page.BankRule -> "rule|${page.ruleId.orEmpty()}|${page.capturedId ?: ""}"
                }
            },
        )
    },
    restore = { saved ->
        @Suppress("UNCHECKED_CAST")
        (saved as List<String>).mapNotNull { entry ->
            val parts = entry.split('|')
            val id = parts.getOrNull(1)?.ifEmpty { null }
            when (parts[0]) {
                "tx" -> Page.Transaction(
                    id = id,
                    type = parts.getOrElse(2) { TransactionType.EXPENSE.storageValue },
                    recurringId = parts.getOrNull(3)?.ifEmpty { null },
                    recurringIndex = parts.getOrNull(4)?.toIntOrNull() ?: -1,
                    draftId = parts.getOrNull(5)?.ifEmpty { null },
                )
                "acc" -> Page.Account(id)
                "quick-expense", "quick" -> {
                    val transfer = parts.getOrNull(3) == "true"
                    val destination = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let {
                        if (transfer) OperationDestination.Account(it) else OperationDestination.Category(it)
                    }
                    Page.QuickOperation(id, destination, transfer)
                }
                "manage-accounts" -> Page.ManageAccounts
                "cat" -> Page.Category(id, parts.getOrElse(2) { TransactionType.EXPENSE.storageValue })
                "cats" -> Page.Categories
                "calendar" -> Page.Calendar
                "settings" -> Page.Settings
                "recurring" -> Page.RecurringList
                "rec" -> Page.Recurring(id)
                "bank" -> Page.BankSettings
                "captured" -> Page.BankCaptured
                "rule" -> Page.BankRule(id, parts.getOrNull(2)?.toLongOrNull())
                else -> null
            }
        }
    },
)

class MainActivity : ComponentActivity() {

    private val repository get() = (application as MoneyTimeMobileApplication).repository

    private val viewModel: MobileFinanceViewModel by viewModels { MobileFinanceViewModelFactory(repository) }

    private val accountsViewModel: AccountsViewModel by viewModels { AccountsViewModelFactory(repository) }

    private val recurringViewModel: RecurringViewModel by viewModels { RecurringViewModelFactory(repository) }

    private val settingsViewModel: SettingsViewModel by viewModels {
        SettingsViewModelFactory(
            repository = repository,
            rateUpdater = MoneyTimeGraph.rateUpdater(application),
            preferences = MoneyTimeGraph.preferences(application),
            requestSync = { MoneyTimeGraph.syncManager(application).requestPush() },
        )
    }

    private val bankViewModel: BankViewModel by viewModels {
        BankViewModelFactory(MoneyTimeGraph.bankRepository(application), repository)
    }

    /** The editor a notification asked for; consumed once shown. */
    private var pendingPage by mutableStateOf<Page?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // After recreation the page stack already holds the editor, if it was opened.
        if (savedInstanceState == null) pendingPage = pageFor(intent)
        setContent {
            MoneyTimeTheme {
                MoneyTimeApp(
                    viewModel,
                    accountsViewModel,
                    settingsViewModel,
                    recurringViewModel,
                    bankViewModel,
                    pendingPage = pendingPage,
                    onPendingShown = { pendingPage = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pageFor(intent)?.let { pendingPage = it }
    }

    private fun pageFor(intent: Intent): Page? {
        val expense = TransactionType.EXPENSE.storageValue
        intent.getStringExtra(EXTRA_DRAFT_ID)?.let { return Page.Transaction(null, expense, draftId = it) }
        val id = intent.getStringExtra(EXTRA_RECURRING_ID) ?: return null
        val index = intent.getIntExtra(EXTRA_RECURRING_INDEX, -1).takeIf { it >= 0 } ?: return null
        return Page.Transaction(null, expense, recurringId = id, recurringIndex = index)
    }

    companion object {
        /** Set by the notification of a recurring payment without a fixed amount. */
        const val EXTRA_RECURRING_ID = "recurring_id"
        const val EXTRA_RECURRING_INDEX = "recurring_index"

        /** Set by the notification of a draft read from a bank notification. */
        const val EXTRA_DRAFT_ID = "draft_id"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoneyTimeApp(
    viewModel: MobileFinanceViewModel,
    accountsViewModel: AccountsViewModel,
    settingsViewModel: SettingsViewModel,
    recurringViewModel: RecurringViewModel,
    bankViewModel: BankViewModel,
    pendingPage: Page?,
    onPendingShown: () -> Unit,
) {
    // Tabs plus a stack of pages above them. The tabs keep their scroll position because they are
    // never popped; a page covers them until it is closed.
    var tab by rememberSaveable { mutableStateOf(Tab.Journal) }
    var pages by rememberSaveable(stateSaver = PageStackSaver) { mutableStateOf(emptyList<Page>()) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun open(page: Page) {
        pages = pages + page
    }

    fun close() {
        pages = pages.dropLast(1)
    }

    BackHandler(enabled = pages.isNotEmpty()) { close() }

    // "Ввести сумму" or a bank draft in a notification: the record editor over the journal, so Back
    // lands there.
    LaunchedEffect(pendingPage) {
        val page = pendingPage ?: return@LaunchedEffect
        tab = Tab.Journal
        pages = listOf(page)
        onPendingShown()
    }

    // Back from a filtered journal drops the filter first, and from a day opened in the calendar
    // or a category in the statistics goes back there: the tabs are not on the page stack, so
    // without this Back would close the app.
    var journalReturnTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val filterActive = viewModel.filter.collectAsStateWithLifecycle().value.isActive
    BackHandler(enabled = pages.isEmpty() && tab == Tab.Journal && filterActive) {
        viewModel.clearFilter()
        journalReturnTarget?.let { target ->
            if (target == RETURN_CALENDAR) pages = listOf(Page.Calendar)
            else tab = Tab.entries.first { it.label == target }
        }
        journalReturnTarget = null
    }

    when (val page = pages.lastOrNull()) {
        is Page.QuickOperation -> {
            QuickExpenseScreen(
                viewModel = viewModel,
                initialAccountId = page.sourceId,
                initialDestination = page.destination,
                startWithTransfer = page.transfer,
                onClose = ::close,
                onIncome = {
                    pages = pages.dropLast(1) + Page.Transaction(id = null, type = TransactionType.INCOME.storageValue)
                },
            )
            return
        }
        Page.ManageAccounts -> {
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text("Управление счетами") },
                    navigationIcon = {
                        IconButton(onClick = ::close) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    },
                )
            }) { padding ->
                AccountsScreen(
                    viewModel = accountsViewModel,
                    onEditAccount = { open(Page.Account(it)) },
                    onAddAccount = { open(Page.Account(id = null)) },
                    contentPadding = padding,
                )
            }
            return
        }
        is Page.Transaction -> {
            TransactionEditorScreen(
                viewModel = viewModel,
                transactionId = page.id,
                initialType = page.type,
                fromRecurringId = page.recurringId,
                fromRecurringIndex = page.recurringIndex,
                prefill = page.draftId?.let { draftId -> { bankViewModel.prefillFor(draftId) } },
                onSavedOnAccount = page.draftId?.let { draftId -> { accountId -> bankViewModel.markBooked(draftId, accountId) } },
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        is Page.Account -> {
            AccountEditorScreen(
                viewModel = accountsViewModel,
                accountId = page.id,
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        is Page.Category -> {
            CategoryEditorScreen(
                viewModel = viewModel,
                categoryId = page.id,
                type = page.type,
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        Page.Categories -> {
            CategoriesSettingsScreen(
                viewModel = viewModel,
                onEditCategory = { category -> open(Page.Category(category.id, category.type)) },
                onAddCategory = { type -> open(Page.Category(id = null, type = type)) },
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        Page.Calendar -> {
            CalendarScreen(
                viewModel = viewModel,
                onShowInJournal = {
                    pages = emptyList()
                    tab = Tab.Journal
                    journalReturnTarget = RETURN_CALENDAR
                },
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        Page.Settings -> {
            SettingsScreen(
                viewModel = settingsViewModel,
                onOpenCategories = { open(Page.Categories) },
                onOpenRecurring = { open(Page.RecurringList) },
                onOpenBank = { open(Page.BankSettings) },
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        Page.BankSettings -> {
            val accounts by viewModel.accounts.collectAsStateWithLifecycle()
            BankSettingsScreen(
                viewModel = bankViewModel,
                accounts = accounts,
                onAddRule = { open(Page.BankCaptured) },
                onEditRule = { id -> open(Page.BankRule(ruleId = id, capturedId = null)) },
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        Page.BankCaptured -> {
            CapturedPickerScreen(
                viewModel = bankViewModel,
                // The picker gives way to the editor: saving returns straight to the settings.
                onPick = { id -> pages = pages.dropLast(1) + Page.BankRule(ruleId = null, capturedId = id) },
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        is Page.BankRule -> {
            RuleEditorScreen(
                viewModel = bankViewModel,
                ruleId = page.ruleId,
                capturedId = page.capturedId,
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        Page.RecurringList -> {
            RecurringListScreen(
                viewModel = recurringViewModel,
                onEdit = { id -> open(Page.Recurring(id)) },
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        is Page.Recurring -> {
            RecurringEditorScreen(
                viewModel = recurringViewModel,
                financeViewModel = viewModel,
                paymentId = page.id,
                onClose = ::close,
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        null -> Unit
    }

    val onDeleteRequested: (TransactionEntity) -> Unit = { transaction ->
        viewModel.delete(transaction)
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "Запись удалена",
                actionLabel = "Отменить",
                // Material 3 defaults to Indefinite as soon as there is an action, which leaves the
                // bar hanging over the list and queues one per swipe. Long, not Short: four seconds
                // is not enough to notice a deletion and decide to undo it.
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(transaction.id)
        }
    }

    Scaffold( // the tabs; any open page above returns before this
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(tab.label) },
                actions = {
                    if (tab == Tab.Journal) {
                        IconButton(onClick = { open(Page.Calendar) }) {
                            Icon(Icons.Filled.DateRange, contentDescription = "Календарь")
                        }
                    }
                    if (tab == Tab.Accounts) {
                        TextButton(onClick = { open(Page.ManageAccounts) }) { Text("Управление") }
                    }
                    IconButton(onClick = { open(Page.Settings) }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Настройки")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (tab == Tab.Journal) {
                FloatingActionButton(
                    onClick = { open(Page.QuickOperation()) },
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Добавить запись")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == Tab.Journal,
                    onClick = {
                        tab = Tab.Journal
                        journalReturnTarget = null
                    },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text(Tab.Journal.label) },
                )
                NavigationBarItem(
                    selected = tab == Tab.Accounts,
                    onClick = { tab = Tab.Accounts },
                    icon = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null) },
                    label = { Text(Tab.Accounts.label) },
                )
                NavigationBarItem(
                    selected = tab == Tab.Stats,
                    onClick = { tab = Tab.Stats },
                    icon = { Icon(Icons.Filled.PieChart, contentDescription = null) },
                    label = { Text(Tab.Stats.label) },
                )
            }
        },
    ) { innerPadding ->
        val recurring by recurringViewModel.list.collectAsStateWithLifecycle()
        val drafts by bankViewModel.drafts.collectAsStateWithLifecycle()
        when (tab) {
            Tab.Journal -> JournalScreen(
                viewModel = viewModel,
                onEditTransaction = { id -> open(Page.Transaction(id, TransactionType.EXPENSE.storageValue)) },
                onDeleteRequested = onDeleteRequested,
                contentPadding = innerPadding,
                hasDuePayments = recurring.due.isNotEmpty() || drafts.isNotEmpty(),
                duePayments = {
                    if (drafts.isNotEmpty()) {
                        BankDraftsCard(
                            drafts = drafts,
                            onBook = { item ->
                                open(Page.Transaction(id = null, type = item.draft.type, draftId = item.draft.id))
                            },
                            onDismiss = { item -> bankViewModel.dismiss(item.draft.id) },
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        )
                    }
                    if (recurring.due.isNotEmpty()) {
                        DuePaymentsCard(
                            due = recurring.due,
                            today = recurring.today,
                            onPay = recurringViewModel::pay,
                            onEdit = { item ->
                                open(
                                    Page.Transaction(
                                        id = null,
                                        type = item.payment.type,
                                        recurringId = item.payment.id,
                                        recurringIndex = item.payment.nextIndex,
                                    ),
                                )
                            },
                            onSkip = recurringViewModel::skip,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        )
                    }
                },
            )
            Tab.Accounts -> AccountsEntryScreen(
                viewModel = accountsViewModel,
                financeViewModel = viewModel,
                contentPadding = innerPadding,
                onPick = { source, destination ->
                    open(Page.QuickOperation(source, destination, transfer = destination is OperationDestination.Account))
                },
                onTransfer = { source -> open(Page.QuickOperation(sourceId = source, transfer = true)) },
            )
            Tab.Stats -> StatsScreen(
                viewModel = viewModel,
                onShowInJournal = {
                    tab = Tab.Journal
                    journalReturnTarget = Tab.Stats.label
                },
                contentPadding = innerPadding,
            )
        }
    }
}
