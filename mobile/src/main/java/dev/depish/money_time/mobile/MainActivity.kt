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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.mobile.screens.CategoriesScreen
import dev.depish.money_time.mobile.screens.CategoryEditorScreen
import dev.depish.money_time.mobile.screens.JournalScreen
import dev.depish.money_time.mobile.screens.SettingsScreen
import dev.depish.money_time.mobile.viewmodel.SettingsViewModel
import dev.depish.money_time.mobile.viewmodel.SettingsViewModelFactory
import dev.depish.money_time.mobile.screens.StatsScreen
import dev.depish.money_time.mobile.screens.TransactionEditorScreen
import dev.depish.money_time.mobile.theme.MoneyTimeTheme
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModel
import dev.depish.money_time.mobile.viewmodel.MobileFinanceViewModelFactory
import kotlinx.coroutines.launch

private enum class Tab(val label: String) {
    Journal("Журнал"),
    Stats("Статистика"),
    Categories("Категории"),
}

/** The one detail screen open above the tabs, if any. */
private sealed interface Editor {
    /** Null [transactionId] opens the editor on a new record. */
    data class Transaction(val transactionId: String?) : Editor

    /** Null [categoryId] creates a new category of [type]. */
    data class Category(val categoryId: String?, val type: String) : Editor
}

class MainActivity : ComponentActivity() {

    private val viewModel: MobileFinanceViewModel by viewModels {
        MobileFinanceViewModelFactory((application as MoneyTimeMobileApplication).repository)
    }

    private val settingsViewModel: SettingsViewModel by viewModels {
        SettingsViewModelFactory(
            (application as MoneyTimeMobileApplication).repository,
            MoneyTimeGraph.rateUpdater(application),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MoneyTimeTheme {
                MoneyTimeApp(viewModel, settingsViewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoneyTimeApp(viewModel: MobileFinanceViewModel, settingsViewModel: SettingsViewModel) {
    // A few tabs and one detail screen: a state pair says everything a back stack would, and the
    // tabs keep their own scroll position because they are never popped.
    var tab by rememberSaveable { mutableStateOf(Tab.Journal) }
    var editor by remember { mutableStateOf<Editor?>(null) }
    // Saveable, unlike the editors: settings launch the system file picker, and if the activity is
    // recreated meanwhile, the picked file is delivered to a launcher on this screen — it must
    // still be showing, or the result is dropped.
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = editor != null || settingsOpen) {
        if (editor != null) editor = null else settingsOpen = false
    }

    if (settingsOpen && editor == null) {
        SettingsScreen(
            viewModel = settingsViewModel,
            onClose = { settingsOpen = false },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }

    when (val currentEditor = editor) {
        is Editor.Transaction -> {
            TransactionEditorScreen(
                viewModel = viewModel,
                transactionId = currentEditor.transactionId,
                onClose = { editor = null },
                modifier = Modifier.fillMaxSize(),
            )
            return
        }
        is Editor.Category -> {
            CategoryEditorScreen(
                viewModel = viewModel,
                categoryId = currentEditor.categoryId,
                type = currentEditor.type,
                onClose = { editor = null },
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

    Scaffold( // the tabs; the editor above returns before this
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(tab.label) },
                actions = {
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Настройки")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (tab == Tab.Journal) {
                FloatingActionButton(onClick = { editor = Editor.Transaction(transactionId = null) }) {
                    Icon(Icons.Filled.Add, contentDescription = "Добавить запись")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == Tab.Journal,
                    onClick = { tab = Tab.Journal },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text(Tab.Journal.label) },
                )
                NavigationBarItem(
                    selected = tab == Tab.Stats,
                    onClick = { tab = Tab.Stats },
                    icon = { Icon(Icons.Filled.PieChart, contentDescription = null) },
                    label = { Text(Tab.Stats.label) },
                )
                NavigationBarItem(
                    selected = tab == Tab.Categories,
                    onClick = { tab = Tab.Categories },
                    icon = { Icon(Icons.Filled.Category, contentDescription = null) },
                    label = { Text(Tab.Categories.label) },
                )
            }
        },
    ) { innerPadding ->
        when (tab) {
            Tab.Journal -> JournalScreen(
                viewModel = viewModel,
                onEditTransaction = { id -> editor = Editor.Transaction(id) },
                onDeleteRequested = onDeleteRequested,
                contentPadding = innerPadding,
            )
            Tab.Stats -> StatsScreen(viewModel = viewModel, contentPadding = innerPadding)
            Tab.Categories -> CategoriesScreen(
                viewModel = viewModel,
                onEditCategory = { category -> editor = Editor.Category(category.id, category.type) },
                onAddCategory = { type -> editor = Editor.Category(categoryId = null, type = type) },
                contentPadding = innerPadding,
            )
        }
    }
}
