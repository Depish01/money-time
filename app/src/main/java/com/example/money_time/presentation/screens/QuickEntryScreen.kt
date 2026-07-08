package com.example.money_time.presentation.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwipeToDismissBox
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextToggleButton
import com.example.money_time.data.TransactionType
import com.example.money_time.presentation.components.CategoryGrid
import com.example.money_time.presentation.components.NumericKeypad
import com.example.money_time.presentation.viewmodel.FinanceViewModel

private enum class EntryStep { AMOUNT, CATEGORY }

@Composable
fun QuickEntryScreen(
    viewModel: FinanceViewModel,
    onOpenJournal: () -> Unit,
) {
    var step by remember { mutableStateOf(EntryStep.AMOUNT) }

    if (step == EntryStep.CATEGORY) {
        SwipeToDismissBox(onDismissed = { step = EntryStep.AMOUNT }) { isBackground ->
            if (isBackground) {
                AmountStep(viewModel = viewModel, onOpenJournal = {}, onNext = {})
            } else {
                CategoryStep(
                    viewModel = viewModel,
                    onCategorySelected = { step = EntryStep.AMOUNT },
                )
            }
        }
    } else {
        AmountStep(
            viewModel = viewModel,
            onOpenJournal = onOpenJournal,
            onNext = { step = EntryStep.CATEGORY },
        )
    }
}

@Composable
private fun AmountStep(
    viewModel: FinanceViewModel,
    onOpenJournal: () -> Unit,
    onNext: () -> Unit,
) {
    val selectedType by viewModel.selectedType.collectAsStateWithLifecycle()
    val amountInput by viewModel.amountInput.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val isExpense = selectedType == TransactionType.EXPENSE

    ScreenScaffold(scrollState = scrollState) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = onOpenJournal) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Журнал")
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                TextToggleButton(
                    checked = isExpense,
                    onCheckedChange = { checked -> if (checked) viewModel.selectType(TransactionType.EXPENSE) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Расход")
                }
                Spacer(Modifier.width(4.dp))
                TextToggleButton(
                    checked = !isExpense,
                    onCheckedChange = { checked -> if (checked) viewModel.selectType(TransactionType.INCOME) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Доход")
                }
            }
            Text(
                text = amountInput,
                fontSize = 26.sp,
                color = if (isExpense) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            NumericKeypad(
                onDigit = viewModel::onDigit,
                onDecimalPoint = viewModel::onDecimalPoint,
                onBackspace = viewModel::onBackspace,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Button(
                onClick = onNext,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text("Далее")
            }
        }
    }
}

@Composable
private fun CategoryStep(
    viewModel: FinanceViewModel,
    onCategorySelected: () -> Unit,
) {
    val categories by viewModel.categoriesForSelectedType.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        CategoryGrid(
            categories = categories,
            onSelect = { category ->
                viewModel.saveTransaction(category, onSaved = onCategorySelected)
            },
            listState = listState,
            contentPadding = contentPadding,
        )
    }
}
