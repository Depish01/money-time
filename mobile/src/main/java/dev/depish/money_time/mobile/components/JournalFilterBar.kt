package dev.depish.money_time.mobile.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.formatPeriod
import dev.depish.money_time.icons.categoryIconFor
import dev.depish.money_time.search.JournalFilter
import dev.depish.money_time.search.JournalPeriod
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

private val EXPENSE = TransactionType.EXPENSE.storageValue
private val INCOME = TransactionType.INCOME.storageValue
private val TRANSFER = TransactionType.TRANSFER.storageValue

private val TYPE_LABELS = listOf(EXPENSE to "Расходы", INCOME to "Доходы", TRANSFER to "Переводы")

/**
 * Search field and filter chips above the journal. The field is hidden behind a "Поиск" chip until
 * it is wanted, so the journal does not lose a row of height to it.
 */
@Composable
fun JournalFilterBar(
    filter: JournalFilter,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    onChange: ((JournalFilter) -> JournalFilter) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val showSearch = searchOpen || filter.query.isNotEmpty()

    Column(modifier = modifier.fillMaxWidth()) {
        if (showSearch) {
            SearchField(
                query = filter.query,
                onQueryChange = { query -> onChange { it.copy(query = query) } },
                onClose = {
                    searchOpen = false
                    onChange { it.copy(query = "") }
                },
                // Opened by a tap on the chip: the user is about to type.
                requestFocus = searchOpen && filter.query.isEmpty(),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // What is switched on goes first, "Сбросить" ahead of it: the row scrolls sideways, and a
            // filter set from the statistics must not hide past the edge of the screen.
            if (filter.isActive) {
                AssistChip(
                    onClick = {
                        searchOpen = false
                        onClear()
                    },
                    label = { Text("Сбросить") },
                    leadingIcon = { ChipIcon(Icons.Filled.Close) },
                )
            }
            val chips = buildList<Pair<Boolean, @Composable () -> Unit>> {
                if (!showSearch) {
                    add(false to {
                        FilterChip(
                            selected = false,
                            onClick = { searchOpen = true },
                            label = { Text("Поиск") },
                            leadingIcon = { ChipIcon(Icons.Filled.Search) },
                        )
                    })
                }
                add((filter.period != null) to {
                    PeriodChip(filter.period, onSelect = { period -> onChange { it.copy(period = period) } })
                })
                // A chosen category already says the type; a chip repeating it would only push the
                // category itself off the screen.
                if (filter.categoryId == null) add((filter.type != null) to { TypeChip(filter, onChange) })
                // With a single account there is nothing to choose between.
                if (accounts.size > 1) add((filter.accountId != null) to { AccountChip(filter, accounts, onChange) })
                if (filter.type != TRANSFER) {
                    add((filter.categoryId != null) to { CategoryChip(filter, categories, onChange) })
                }
            }
            chips.sortedByDescending { (selected, _) -> selected }.forEach { (_, chip) -> chip() }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    requestFocus: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(requestFocus) {
        if (requestFocus) focusRequester.requestFocus()
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text("Заметка, категория, сумма", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Закрыть поиск") }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .focusRequester(focusRequester),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodChip(period: JournalPeriod?, onSelect: (JournalPeriod?) -> Unit) {
    var pickingDates by remember { mutableStateOf(false) }
    MenuChip(
        label = period?.let { formatPeriod(it) } ?: "Период",
        selected = period != null,
        icon = Icons.Filled.DateRange,
    ) { close ->
        val today = LocalDate.now()
        val thisMonth = YearMonth.from(today)
        val choices = listOf(
            "За всё время" to null,
            "Этот месяц" to JournalPeriod.month(thisMonth),
            "Прошлый месяц" to JournalPeriod.month(thisMonth.minusMonths(1)),
            "Этот год" to JournalPeriod.year(today.year),
            "Прошлый год" to JournalPeriod.year(today.year - 1),
        )
        choices.forEach { (label, choice) ->
            DropdownMenuItem(text = { Text(label) }, onClick = { onSelect(choice); close() })
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Выбрать даты…") },
            onClick = {
                close()
                pickingDates = true
            },
        )
    }

    if (pickingDates) {
        // The picker works in UTC midnights, whatever the device's time zone.
        fun LocalDate.pickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        fun Long.pickerDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = period?.start?.pickerMillis(),
            initialSelectedEndDateMillis = period?.endInclusive?.pickerMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingDates = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        val start = state.selectedStartDateMillis?.pickerDate()
                        if (start != null) {
                            // One tapped day is a one-day period.
                            val end = state.selectedEndDateMillis?.pickerDate() ?: start
                            onSelect(JournalPeriod(start, end))
                        }
                        pickingDates = false
                    },
                ) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { pickingDates = false }) { Text("Отмена") } },
        ) {
            DateRangePicker(
                state = state,
                title = { Text("Период", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
                showModeToggle = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TypeChip(filter: JournalFilter, onChange: ((JournalFilter) -> JournalFilter) -> Unit) {
    MenuChip(
        label = TYPE_LABELS.firstOrNull { it.first == filter.type }?.second ?: "Тип",
        selected = filter.type != null,
    ) { close ->
        DropdownMenuItem(text = { Text("Все типы") }, onClick = { onChange { it.copy(type = null) }; close() })
        TYPE_LABELS.forEach { (type, label) ->
            DropdownMenuItem(
                text = { Text(label) },
                onClick = {
                    // A category belongs to one type: keep it only if it still fits.
                    onChange { current ->
                        val categoryFits = type != TRANSFER && current.type in listOf(null, type)
                        current.copy(type = type, categoryId = current.categoryId.takeIf { categoryFits })
                    }
                    close()
                },
            )
        }
    }
}

@Composable
private fun AccountChip(
    filter: JournalFilter,
    accounts: List<AccountEntity>,
    onChange: ((JournalFilter) -> JournalFilter) -> Unit,
) {
    val selected = accounts.firstOrNull { it.id == filter.accountId }
    MenuChip(
        label = selected?.name ?: "Счёт",
        selected = selected != null,
        icon = selected?.let { categoryIconFor(it.icon) },
    ) { close ->
        DropdownMenuItem(text = { Text("Все счета") }, onClick = { onChange { it.copy(accountId = null) }; close() })
        // Archived accounts still hold history worth looking up, so they stay in the list, last.
        accounts.sortedBy { it.deleted }.forEach { account ->
            DropdownMenuItem(
                text = { Text(accountTitle(account) + if (account.deleted) " (в архиве)" else "") },
                leadingIcon = { Icon(categoryIconFor(account.icon), contentDescription = null) },
                onClick = { onChange { it.copy(accountId = account.id) }; close() },
            )
        }
    }
}

@Composable
private fun CategoryChip(
    filter: JournalFilter,
    categories: List<CategoryEntity>,
    onChange: ((JournalFilter) -> JournalFilter) -> Unit,
) {
    val selected = categories.firstOrNull { it.id == filter.categoryId }
    // Expenses first, then income, each in the dial order; archived ones after the live ones. A type
    // chosen on its own narrows the list; one that came with a category does not, so any category
    // can be switched to from here.
    val shown = categories
        .filter { filter.type == null || filter.categoryId != null || it.type == filter.type }
        .sortedWith(compareBy({ it.type != EXPENSE }, { it.deleted }, { it.sortOrder }))
    MenuChip(
        label = selected?.name ?: "Категория",
        selected = selected != null,
        icon = selected?.let { categoryIconFor(it.icon) },
    ) { close ->
        DropdownMenuItem(text = { Text("Все категории") }, onClick = { onChange { it.copy(categoryId = null) }; close() })
        shown.forEachIndexed { index, category ->
            if (index > 0 && category.type != shown[index - 1].type) HorizontalDivider()
            DropdownMenuItem(
                text = { Text(category.name + if (category.deleted) " (в архиве)" else "") },
                leadingIcon = { Icon(categoryIconFor(category.icon), contentDescription = null) },
                // Picking a category also picks its type: "Кафе" among incomes would match nothing.
                onClick = { onChange { it.copy(categoryId = category.id, type = category.type) }; close() },
            )
        }
    }
}

/** A filter chip that opens a menu of choices; [menu] gets a callback that closes it. */
@Composable
private fun MenuChip(
    label: String,
    selected: Boolean,
    icon: ImageVector? = null,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { expanded = true },
            label = { Text(label, maxLines = 1) },
            leadingIcon = icon?.let { { ChipIcon(it) } },
            trailingIcon = { ChipIcon(Icons.Filled.ArrowDropDown) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            menu { expanded = false }
        }
    }
}

@Composable
private fun ChipIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
}
