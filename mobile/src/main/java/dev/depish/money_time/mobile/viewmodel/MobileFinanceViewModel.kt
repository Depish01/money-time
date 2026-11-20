package dev.depish.money_time.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.FinanceRepository
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.formatDayLabel
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val EXPENSE = TransactionType.EXPENSE.storageValue
private val INCOME = TransactionType.INCOME.storageValue

data class TransactionUi(
    val transaction: TransactionEntity,
    val category: CategoryEntity?,
) {
    val isExpense: Boolean get() = transaction.type == EXPENSE
    val isIncome: Boolean get() = transaction.type == INCOME

    /** Neither spent nor earned; excluded from every expense and income total. */
    val isTransfer: Boolean get() = transaction.type == TransactionType.TRANSFER.storageValue
}

/** One day of the journal: the header carries the day's own totals. */
data class DayGroup(
    val label: String,
    val expense: Long,
    val income: Long,
    val items: List<TransactionUi>,
)

/** All amounts in kopecks. */
data class MonthSummary(val expense: Long, val income: Long) {
    val balance: Long get() = income - expense
}

data class CategoryStat(
    val categoryId: String,
    val name: String,
    val icon: String,
    val total: Long,
    val count: Int,
    /** Share of the month's total for this type, 0f..1f. Drives the bar width. */
    val share: Float,
)

data class StatsUi(val total: Long, val rows: List<CategoryStat>)

@OptIn(ExperimentalCoroutinesApi::class)
class MobileFinanceViewModel(private val repository: FinanceRepository) : ViewModel() {

    val expenseCategories: StateFlow<List<CategoryEntity>> =
        repository.categoriesByType(EXPENSE).stateInWhileSubscribed(emptyList())

    val incomeCategories: StateFlow<List<CategoryEntity>> =
        repository.categoriesByType(INCOME).stateInWhileSubscribed(emptyList())

    /** Archived included: resolves old transactions' categories and feeds the archive section. */
    val allCategories: StateFlow<List<CategoryEntity>> =
        repository.categoriesIncludingArchived.stateInWhileSubscribed(emptyList())

    /** Grouping happens here rather than in composition, so scrolling never re-buckets the list. */
    val journal: StateFlow<List<DayGroup>> = combine(
        repository.transactions,
        repository.categoriesIncludingArchived,
    ) { transactions, categories ->
        val categoriesById = categories.associateBy { it.id }
        transactions
            .map { TransactionUi(it, it.categoryId?.let(categoriesById::get)) }
            .groupBy { startOfDay(it.transaction.timestamp) }
            .map { (dayStart, items) ->
                DayGroup(
                    label = formatDayLabel(dayStart),
                    expense = items.filter { it.isExpense }.sumOf { it.transaction.amountMinor },
                    income = items.filter { it.isIncome }.sumOf { it.transaction.amountMinor },
                    items = items,
                )
            }
    }.stateInWhileSubscribed(emptyList())

    val monthSummary: StateFlow<MonthSummary> = currentMonthUpdates()
        .flatMapLatest { month ->
            val (from, until) = month.bounds()
            combine(
                repository.totalBetween(EXPENSE, from, until),
                repository.totalBetween(INCOME, from, until),
            ) { expense, income -> MonthSummary(expense, income) }
        }
        .stateInWhileSubscribed(MonthSummary(0L, 0L))

    private val _selectedMonth = MutableStateFlow(YearMonth.now())
    val selectedMonth: StateFlow<YearMonth> = _selectedMonth.asStateFlow()

    private val _statsType = MutableStateFlow(EXPENSE)
    val statsType: StateFlow<String> = _statsType.asStateFlow()

    val stats: StateFlow<StatsUi> = combine(_selectedMonth, _statsType) { month, type -> month to type }
        .flatMapLatest { (month, type) ->
            val (from, until) = month.bounds()
            combine(
                repository.categoryTotals(type, from, until),
                repository.categoriesIncludingArchived,
            ) { totals, categories ->
                val categoriesById = categories.associateBy { it.id }
                val total = totals.sumOf { it.total }
                StatsUi(
                    total = total,
                    rows = totals.map { row ->
                        val category = categoriesById[row.categoryId]
                        CategoryStat(
                            categoryId = row.categoryId,
                            name = category?.name ?: "Без категории",
                            icon = category?.icon.orEmpty(),
                            total = row.total,
                            count = row.count,
                            share = if (total > 0L) (row.total.toDouble() / total).toFloat() else 0f,
                        )
                    },
                )
            }
        }
        .stateInWhileSubscribed(StatsUi(0L, emptyList()))

    fun showMonth(month: YearMonth) {
        // Nothing has been booked in the future, so the picker stops at the current month.
        if (!month.isAfter(YearMonth.now())) _selectedMonth.value = month
    }

    fun showStatsType(type: String) {
        _statsType.value = type
    }

    suspend fun loadTransaction(id: String): TransactionEntity? = repository.findTransaction(id)

    /** [existing] null means a new record; otherwise the same row is updated in place. */
    fun save(
        existing: TransactionEntity?,
        amountMinor: Long,
        type: String,
        categoryId: String,
        timestamp: Long,
        note: String?,
        onSaved: () -> Unit,
    ) {
        if (amountMinor <= 0L) return
        viewModelScope.launch {
            if (existing == null) {
                repository.addTransaction(amountMinor, type, categoryId, timestamp, note)
            } else {
                repository.updateTransaction(
                    existing.copy(
                        amountMinor = amountMinor,
                        type = type,
                        categoryId = categoryId,
                        timestamp = timestamp,
                        note = note,
                    ),
                )
            }
            onSaved()
        }
    }

    fun delete(transaction: TransactionEntity) {
        viewModelScope.launch { repository.deleteTransaction(transaction) }
    }

    fun restore(transactionId: String) {
        viewModelScope.launch { repository.restoreTransaction(transactionId) }
    }

    // --- categories ---

    /** [existing] null creates a category of [type]; an existing one keeps its type and position. */
    fun saveCategory(
        existing: CategoryEntity?,
        name: String,
        icon: String,
        type: String,
        onSaved: () -> Unit,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            if (existing == null) {
                repository.addCategory(trimmed, icon, type)
            } else {
                repository.updateCategories(listOf(existing.copy(name = trimmed, icon = icon)))
            }
            onSaved()
        }
    }

    fun setCategoryArchived(categoryId: String, archived: Boolean) {
        viewModelScope.launch { repository.setCategoryArchived(categoryId, archived) }
    }

    /** Moves a category one place up ([offset] -1) or down (+1) within its type; this is the dial order. */
    fun moveCategory(type: String, categoryId: String, offset: Int) {
        val current = (if (type == EXPENSE) expenseCategories else incomeCategories).value
        val from = current.indexOfFirst { it.id == categoryId }
        val to = from + offset
        if (from < 0 || to !in current.indices) return
        val reordered = current.map { it.id }.toMutableList().apply { add(to, removeAt(from)) }
        viewModelScope.launch { repository.reorderCategories(reordered) }
    }

    private fun <T> Flow<T>.stateInWhileSubscribed(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}

private fun startOfDay(timestampMillis: Long): Long {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
        .atStartOfDay(zone).toInstant().toEpochMilli()
}

/** Half-open [from, until) bounds of the month in local time. */
private fun YearMonth.bounds(): Pair<Long, Long> {
    val zone = ZoneId.systemDefault()
    val from = atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val until = plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return from to until
}

/** Emits the current month, and again right after it rolls over. */
private fun currentMonthUpdates(): Flow<YearMonth> = flow {
    while (true) {
        val month = YearMonth.now()
        emit(month)
        val (_, until) = month.bounds()
        delay((until - System.currentTimeMillis()).coerceAtLeast(1_000))
    }
}

class MobileFinanceViewModelFactory(private val repository: FinanceRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        MobileFinanceViewModel(repository) as T
}
