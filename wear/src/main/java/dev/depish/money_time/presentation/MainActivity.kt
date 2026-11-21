package dev.depish.money_time.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MoneyTimeApp(viewModel)
        }
    }
}

@Composable
fun MoneyTimeApp(viewModel: FinanceViewModel) {
    MoneytimeTheme {
        AppScaffold {
            val backStack = remember { mutableStateListOf<Route>(Route.Home) }
            val pop = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

            BackHandler(enabled = backStack.size > 1) { pop() }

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
