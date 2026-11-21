package dev.depish.money_time.presentation.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SuccessConfirmationDialog
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.confirmationDialogCurvedText
import dev.depish.money_time.presentation.components.NumericKeypad
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.parseAmountMinor
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.presentation.viewmodel.FinanceViewModel

@Composable
fun AmountEntryScreen(
    viewModel: FinanceViewModel,
    categoryId: String,
    onSaved: () -> Unit,
) {
    val categories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val amountInput by viewModel.amountInput.collectAsStateWithLifecycle()
    val entryAccount by viewModel.entryAccount.collectAsStateWithLifecycle()
    val canSwitchAccount by viewModel.canSwitchAccount.collectAsStateWithLifecycle()
    val category = categories.firstOrNull { it.id == categoryId }
    var saving by remember { mutableStateOf(false) }
    var showConfirmation by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val canSave = !saving && (parseAmountMinor(amountInput) ?: 0L) > 0L

    ScreenScaffold(scrollState = scrollState) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .requestFocusOnHierarchyActive()
                .rotaryScrollable(
                    behavior = RotaryScrollableDefaults.behavior(scrollableState = scrollState),
                    focusRequester = remember { FocusRequester() },
                )
                .verticalScroll(scrollState)
                .padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (category != null) {
                    Icon(
                        imageVector = categoryIconFor(category.icon),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = category?.name ?: "",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
            // Which account pays. Tapping steps to the next one, for this expense only: switching
            // must not cost an extra step on the usual path, where the watch account is right.
            entryAccount?.let { account ->
                Text(
                    text = account.name + if (canSwitchAccount) " ⇄" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clickable(enabled = canSwitchAccount, onClick = viewModel::nextAccount)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text(
                text = amountInput + " " + Currencies.label(entryAccount?.currency ?: Currencies.BASE),
                fontSize = 28.sp,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                modifier = Modifier.padding(vertical = 2.dp),
            )
            NumericKeypad(
                onDigit = viewModel::onDigit,
                onDecimalPoint = viewModel::onDecimalPoint,
                onBackspace = viewModel::onBackspace,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            Button(
                onClick = {
                    saving = true
                    viewModel.saveExpense(categoryId, onSaved = { showConfirmation = true })
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = "Сохранить",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    val confirmationTextStyle = ConfirmationDialogDefaults.curvedTextStyle
    SuccessConfirmationDialog(
        visible = showConfirmation,
        onDismissRequest = {
            showConfirmation = false
            onSaved()
        },
        curvedText = { confirmationDialogCurvedText("Сохранено", confirmationTextStyle) },
        durationMillis = 1_500L,
    )
}
