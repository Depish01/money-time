package dev.depish.money_time.presentation

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.SwipeToDismissBox
import dev.depish.money_time.MoneyTimeApplication
import dev.depish.money_time.presentation.screens.AmountEntryScreen
import dev.depish.money_time.presentation.screens.CategoryPickerScreen
import dev.depish.money_time.presentation.screens.HomeScreen
import dev.depish.money_time.presentation.screens.JournalScreen
import dev.depish.money_time.presentation.theme.MoneytimeTheme
import dev.depish.money_time.presentation.viewmodel.FinanceViewModel
import dev.depish.money_time.presentation.viewmodel.FinanceViewModelFactory

private sealed interface Route {
    data object Home : Route
    data object Journal : Route
    data object PickCategory : Route
    data class EnterAmount(val categoryId: String) : Route
}

class MainActivity : ComponentActivity() {

    private val viewModel: FinanceViewModel by viewModels {
        FinanceViewModelFactory(
            (application as MoneyTimeApplication).repository,
            dev.depish.money_time.data.MoneyTimeGraph.preferences(application),
        )
    }

    /** Bumped each time the tile asks for a new expense, so the same request twice still counts. */
    private var addExpenseRequests by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only a fresh launch: after a rotation or process restore the intent was already handled.
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            MoneyTimeApp(viewModel, addExpenseRequests)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.getStringExtra(EXTRA_OPEN) == OPEN_ADD_EXPENSE) addExpenseRequests++
    }

    companion object {
        /** Set by the tile: where the app should open. */
        const val EXTRA_OPEN = "open"
        const val OPEN_ADD_EXPENSE = "add_expense"
    }
}

@Composable
fun MoneyTimeApp(viewModel: FinanceViewModel, addExpenseRequests: Int = 0) {
    MoneytimeTheme {
        AppScaffold {
            val backStack = remember { mutableStateListOf<Route>(Route.Home) }
            val pop = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

            BackHandler(enabled = backStack.size > 1) { pop() }

            // The tile's "+" goes straight to the dial, over Home so that back still lands there.
            LaunchedEffect(addExpenseRequests) {
                if (addExpenseRequests > 0) {
                    backStack.clear()
                    backStack.add(Route.Home)
                    backStack.add(Route.PickCategory)
                }
            }

            @Composable
            fun RouteContent(route: Route) {
                when (route) {
                    Route.Home -> HomeScreen(
                        viewModel = viewModel,
                        onAddExpense = { backStack.add(Route.PickCategory) },
                        onOpenJournal = { backStack.add(Route.Journal) },
                    )
                    Route.Journal -> JournalScreen(viewModel = viewModel)
                    Route.PickCategory -> CategoryPickerScreen(
                        viewModel = viewModel,
                        onCategoryChosen = { categoryId ->
                            viewModel.chooseCategory(categoryId)
                            backStack.add(Route.EnterAmount(categoryId))
                        },
                    )
                    is Route.EnterAmount -> AmountEntryScreen(
                        viewModel = viewModel,
                        categoryId = route.categoryId,
                        onSaved = {
                            backStack.clear()
                            backStack.add(Route.Home)
                        },
                    )
                }
            }

            val current = backStack.last()
            if (backStack.size == 1) {
                RouteContent(current)
            } else {
                val previous = backStack[backStack.lastIndex - 1]
                SwipeToDismissBox(
                    onDismissed = { pop() },
                    backgroundKey = previous,
                    contentKey = current,
                ) { isBackground ->
                    RouteContent(if (isBackground) previous else current)
                }
            }
        }
    }
}
