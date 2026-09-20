package dev.depish.money_time.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatRelativeTime

/**
 * Placeholder phone UI: it only proves the shared `:core-data` module reads the same database on
 * the phone. The real screens (journal, editing, reports) and the Data Layer sync come next.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as MoneyTimeMobileApplication).repository
        setContent {
            MaterialTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    val transactions by repository.transactions.collectAsStateWithLifecycle(emptyList())
                    val categories by repository.categories.collectAsStateWithLifecycle(emptyList())
                    TransactionList(
                        transactions = transactions,
                        categoriesById = categories.associateBy { it.id },
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }
}

@Composable
private fun TransactionList(
    transactions: List<TransactionEntity>,
    categoriesById: Map<String, CategoryEntity>,
    modifier: Modifier = Modifier,
) {
    if (transactions.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Пока нет расходов", style = MaterialTheme.typography.bodyLarge)
        }
        return
    }

    LazyColumn(modifier = modifier.fillMaxSize()) {
        items(transactions, key = { it.id }) { transaction ->
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(
                    text = categoriesById[transaction.categoryId]?.name ?: "Без категории",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = "${formatAmount(transaction.amount)} · ${formatRelativeTime(transaction.timestamp)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()
        }
    }
}
