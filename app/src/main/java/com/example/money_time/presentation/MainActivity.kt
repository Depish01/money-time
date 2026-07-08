package com.example.money_time.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.SwipeToDismissBox
import com.example.money_time.MoneyTimeApplication
import com.example.money_time.presentation.screens.JournalScreen
import com.example.money_time.presentation.screens.QuickEntryScreen
import com.example.money_time.presentation.theme.MoneytimeTheme
import com.example.money_time.presentation.viewmodel.FinanceViewModel
import com.example.money_time.presentation.viewmodel.FinanceViewModelFactory

private enum class AppScreen { QUICK_ENTRY, JOURNAL }

class MainActivity : ComponentActivity() {

    private val viewModel: FinanceViewModel by viewModels {
        FinanceViewModelFactory((application as MoneyTimeApplication).repository)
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
            var screen by remember { mutableStateOf(AppScreen.QUICK_ENTRY) }

            if (screen == AppScreen.JOURNAL) {
                SwipeToDismissBox(onDismissed = { screen = AppScreen.QUICK_ENTRY }) { isBackground ->
                    if (isBackground) {
                        QuickEntryScreen(viewModel = viewModel, onOpenJournal = {})
                    } else {
                        JournalScreen(viewModel = viewModel)
                    }
                }
            } else {
                QuickEntryScreen(
                    viewModel = viewModel,
                    onOpenJournal = { screen = AppScreen.JOURNAL },
                )
            }
        }
    }
}
