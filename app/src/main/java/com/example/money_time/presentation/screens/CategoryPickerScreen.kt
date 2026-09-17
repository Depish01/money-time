package com.example.money_time.presentation.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ScreenScaffold
import com.example.money_time.presentation.components.CategoryDial
import com.example.money_time.presentation.viewmodel.FinanceViewModel

@Composable
fun CategoryPickerScreen(
    viewModel: FinanceViewModel,
    onCategoryChosen: (categoryId: String) -> Unit,
) {
    val picker by viewModel.categoryPicker.collectAsStateWithLifecycle()

    // Time text is hidden: the selected category sits at 12 o'clock, right where the clock would be.
    ScreenScaffold(timeText = {}) {
        picker?.let { state ->
            CategoryDial(
                categories = state.categories,
                initialIndex = state.initialIndex,
                onCategoryChosen = { category -> onCategoryChosen(category.id) },
            )
        }
    }
}
