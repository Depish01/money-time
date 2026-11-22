package dev.depish.money_time.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.mobile.screens.AccountEditorScreen
import dev.depish.money_time.mobile.screens.AccountsScreen
import dev.depish.money_time.mobile.screens.CategoriesSettingsScreen
import dev.depish.money_time.mobile.screens.CategoryEditorScreen
import dev.depish.money_time.mobile.screens.JournalScreen
import dev.depish.money_time.mobile.screens.SettingsScreen
import dev.depish.money_time.mobile.screens.StatsScreen
import dev.depish.money_time.mobile.screens.TransactionEditorScreen
import dev.depish.money_time.mobile.theme.MoneyTimeTheme
import dev.depish.money_time.mobile.viewmodel.AccountsViewModel
import dev.depish.money_time.mobile.viewmodel.AccountsViewModelFactory
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModelFactory
import dev.depish.money_time.mobile.viewmodel.SettingsViewModel
import dev.depish.money_time.mobile.viewmodel.SettingsViewModelFactory
import kotlinx.coroutines.launch

private enum class Tab(val label: String) {
    Journal("Журнал"),
    Accounts("Счета"),
    Stats("Статистика"),
}

/** A screen opened above the tabs. They stack: Settings → Categories → one category. */
private sealed interface Page {
    /** Null [id] opens the editor on a new record of [type]. */
    data class Transaction(val id: String?, val type: String) : Page

    data class Account(val id: String?) : Page

    /** Null [id] creates a new category of [type]. */
    data class Category(val id: String?, val type: String) : Page

    data object Categories : Page

    data object Settings : Page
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
                    is Page.Transaction -> "tx|${page.id.orEmpty()}|${page.type}"
                    is Page.Account -> "acc|${page.id.orEmpty()}"
                    is Page.Category -> "cat|${page.id.orEmpty()}|${page.type}"
                    Page.Categories -> "cats"
                    Page.Settings -> "settings"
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
                "tx" -> Page.Transaction(id, parts.getOrElse(2) { TransactionType.EXPENSE.storageValue })
                "acc" -> Page.Account(id)
                "cat" -> Page.Category(id, parts.getOrElse(2) { TransactionType.EXPENSE.storageValue })
                "cats" -> Page.Categories
                "settings" -> Page.Settings
                else -> null
            }
        }
    },
)

class MainActivity : ComponentActivity() {

    private val repository get() = (application as MoneyTimeMobileApplication).repository

    private val viewModel: MobileFinanceViewModel by viewModels { MobileFinanceViewModelFactory(repository) }

    private val accountsViewModel: AccountsViewModel by viewModels { AccountsViewModelFactory(repository) }

    private val settingsViewModel: SettingsViewModel by viewModels {
        SettingsViewModelFactory(
            repository = repository,
            rateUpdater = MoneyTimeGraph.rateUpdater(application),
            preferences = MoneyTimeGraph.preferences(application),
            requestSync = { MoneyTimeGraph.syncManager(application).requestPush() },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MoneyTimeTheme {
                MoneyTimeApp(viewModel, accountsViewModel, settingsViewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoneyTimeApp(
    viewModel: MobileFinanceViewModel,
    accountsViewModel: AccountsViewModel,
    settingsViewModel: SettingsViewModel,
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

    // Back from a filtered journal drops the filter first, and from a category opened in the
    // statistics goes back there: the tabs are not on the page stack, so without this Back would
    // close the app.
    var journalOpenedFromStats by rememberSaveable { mutableStateOf(false) }
    val filterActive = viewModel.filter.collectAsStateWithLifecycle().value.isActive
    BackHandler(enabled = pages.isEmpty() && tab == Tab.Journal && filterActive) {
        viewModel.clearFilter()
        if (journalOpenedFromStats) tab = Tab.Stats
        journalOpenedFromStats = false
    }

    when (val page = pages.lastOrNull()) {
        is Page.Transaction -> {
            TransactionEditorScreen(
                viewModel = viewModel,
                transactionId = page.id,
                initialType = page.type,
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
        Page.Settings -> {
            SettingsScreen(
                viewModel = settingsViewModel,
                onOpenCategories = { open(Page.Categories) },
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
                    onClick = { open(Page.Transaction(id = null, type = TransactionType.EXPENSE.storageValue)) },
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
                        journalOpenedFromStats = false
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
        when (tab) {
            Tab.Journal -> JournalScreen(
                viewModel = viewModel,
                onEditTransaction = { id -> open(Page.Transaction(id, TransactionType.EXPENSE.storageValue)) },
                onDeleteRequested = onDeleteRequested,
                contentPadding = innerPadding,
            )
            Tab.Accounts -> AccountsScreen(
                viewModel = accountsViewModel,
                onEditAccount = { id -> open(Page.Account(id)) },
                onAddAccount = { open(Page.Account(id = null)) },
                onTransfer = { open(Page.Transaction(id = null, type = TransactionType.TRANSFER.storageValue)) },
                contentPadding = innerPadding,
            )
            Tab.Stats -> StatsScreen(
                viewModel = viewModel,
                onShowInJournal = {
                    tab = Tab.Journal
                    journalOpenedFromStats = true
                },
                contentPadding = innerPadding,
            )
        }
    }
}
