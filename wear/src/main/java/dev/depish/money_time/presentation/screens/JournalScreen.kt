package dev.depish.money_time.presentation.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.depish.money_time.presentation.components.TransactionRow
import dev.depish.money_time.presentation.viewmodel.FinanceViewModel

@Composable
fun JournalScreen(viewModel: FinanceViewModel) {
    val transactions by viewModel.recentTransactions.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        if (transactions.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Записей пока нет")
            }
        } else {
            ScalingLazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                item { ListHeader { Text("Журнал") } }
                items(transactions, key = { it.transaction.id }) { entry ->
                    TransactionRow(
                        transaction = entry.transaction,
                        category = entry.category,
                        currency = entry.currency,
                        onDelete = { viewModel.deleteTransaction(entry.transaction) },
                    )
                }
            }
        }
    }
}
