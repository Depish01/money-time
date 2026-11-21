package dev.depish.money_time.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.FinanceRepository
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.formatDayLabel
import dev.depish.money_time.rates.CurrencyAmount
import dev.depish.money_time.rates.CurrencyConverter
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
    val account: AccountEntity?,
    /** Transfers only. */
    val toAccount: AccountEntity? = null,
    /** Off while there is a single account: then naming it on every row is just noise. */
    val showAccount: Boolean = false,
) {
    val isExpense: Boolean get() = transaction.type == EXPENSE
    val isIncome: Boolean get() = transaction.type == INCOME

    /** Neither spent nor earned; excluded from every expense and income total. */
    val isTransfer: Boolean get() = transaction.type == TransactionType.TRANSFER.storageValue

    /** The currency [TransactionEntity.amountMinor] is in. Base until the account has synced in. */
    val currency: String get() = account?.currency ?: Currencies.BASE
}

/**
 * One day of the journal: the header carries the day's own totals, converted into the base
 * currency. Each row in [items] keeps its own currency.
 */
data class DayGroup(
    val label: String,
    val expense: ConvertedTotal,
    val income: ConvertedTotal,
    val items: List<TransactionUi>,
)

data class MonthSummary(val expense: ConvertedTotal, val income: ConvertedTotal) {
    val balance: ConvertedTotal get() = income - expense

    /** Currencies left out of the totals for lack of a rate. */
    val missingCurrencies: Set<String> get() = expense.missingCurrencies + income.missingCurrencies
}

data class CategoryStat(
    val categoryId: String,
    val name: String,
    val icon: String,
    val total: ConvertedTotal,
    val count: Int,
    /** Share of the month's total for this type, 0f..1f. Drives the bar width. */
    val share: Float,
)

data class StatsUi(val total: ConvertedTotal, val rows: List<CategoryStat>)

@OptIn(ExperimentalCoroutinesApi::class)
class MobileFinanceViewModel(private val repository: FinanceRepository) : ViewModel() {

    val expenseCategories: StateFlow<List<CategoryEntity>> =
        repository.categoriesByType(EXPENSE).stateInWhileSubscribed(emptyList())

    val incomeCategories: StateFlow<List<CategoryEntity>> =
        repository.categoriesByType(INCOME).stateInWhileSubscribed(emptyList())

    /** Accounts a new record can be booked on, in the user's order. */
    val accounts: StateFlow<List<AccountEntity>> = repository.accounts.stateInWhileSubscribed(emptyList())

    /** Archived included, so a record on an archived account still shows it in the editor. */
    val allAccounts: StateFlow<List<AccountEntity>> =
        repository.accountsIncludingArchived.stateInWhileSubscribed(emptyList())

    /**
     * Where a new record goes unless the user picks otherwise: the account of the latest expense or
     * income — people tend to pay from the same card for a while — or else the first account.
     */
    val defaultAccountId: StateFlow<String?> = combine(repository.transactions, repository.accounts) { records, accounts ->
        val activeIds = accounts.map { it.id }.toSet()
        records.firstOrNull { it.type != TransactionType.TRANSFER.storageValue && it.accountId in activeIds }?.accountId
            ?: accounts.firstOrNull()?.id
    }.stateInWhileSubscribed(null)

    /** For suggesting what a transfer between currencies delivers; the user can always overwrite it. */
    val converter: StateFlow<CurrencyConverter> =
        repository.converter.stateInWhileSubscribed(CurrencyConverter.EMPTY)

    /** Archived included: resolves old transactions' categories and feeds the archive section. */
    val allCategories: StateFlow<List<CategoryEntity>> =
        repository.categoriesIncludingArchived.stateInWhileSubscribed(emptyList())

    /** Grouping happens here rather than in composition, so scrolling never re-buckets the list. */
    val journal: StateFlow<List<DayGroup>> = combine(
        repository.transactions,
        repository.categoriesIncludingArchived,
        repository.accountsIncludingArchived,
        repository.converter,
    ) { transactions, categories, accounts, converter ->
        val categoriesById = categories.associateBy { it.id }
        val showAccount = accounts.count { !it.deleted } > 1
        val accountsById = accounts.associateBy { it.id }
        transactions
            .map {
                TransactionUi(
                    transaction = it,
                    category = it.categoryId?.let(categoriesById::get),
                    account = accountsById[it.accountId],
                    toAccount = it.toAccountId?.let(accountsById::get),
                    showAccount = showAccount,
                )
            }
            .groupBy { startOfDay(it.transaction.timestamp) }
            .map { (dayStart, items) ->
                fun total(rows: List<TransactionUi>) =
                    converter.total(rows.map { CurrencyAmount(it.currency, it.transaction.amountMinor) })
                DayGroup(
                    label = formatDayLabel(dayStart),
                    expense = total(items.filter { it.isExpense }),
                    income = total(items.filter { it.isIncome }),
                    items = items,
                )
            }
    }.stateInWhileSubscribed(emptyList())

    val monthSummary: StateFlow<MonthSummary> = currentMonthUpdates()
        .flatMapLatest { month ->
            val (from, until) = month.bounds()
            combine(
                repository.convertedTotal(EXPENSE, from, until),
                repository.convertedTotal(INCOME, from, until),
            ) { expense, income -> MonthSummary(expense, income) }
        }
        .stateInWhileSubscribed(MonthSummary(ConvertedTotal.ZERO, ConvertedTotal.ZERO))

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
                repository.converter,
            ) { totals, categories, converter ->
                val categoriesById = categories.associateBy { it.id }
                // SQL splits each category by currency; one bar per category is what the screen shows.
                val perCategory = totals.groupBy { it.categoryId }.map { (categoryId, rows) ->
                    Triple(
                        categoryId,
                        converter.total(rows.map { CurrencyAmount(it.currency, it.total) }),
                        rows.sumOf { it.count },
                    )
                }
                val total = perCategory.fold(ConvertedTotal.ZERO) { sum, (_, categoryTotal, _) -> sum + categoryTotal }
                StatsUi(
                    total = total,
                    rows = perCategory
                        .sortedByDescending { (_, categoryTotal, _) -> categoryTotal.baseMinor }
                        .map { (categoryId, categoryTotal, count) ->
                            val category = categoriesById[categoryId]
                            CategoryStat(
                                categoryId = categoryId,
                                name = category?.name ?: "Без категории",
                                icon = category?.icon.orEmpty(),
                                total = categoryTotal,
                                count = count,
                                share = if (total.baseMinor > 0L) {
                                    (categoryTotal.baseMinor.toDouble() / total.baseMinor).toFloat()
                                } else {
                                    0f
                                },
                            )
                        },
                )
            }
        }
        .stateInWhileSubscribed(StatsUi(ConvertedTotal.ZERO, emptyList()))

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
        accountId: String,
        timestamp: Long,
        note: String?,
        onSaved: () -> Unit,
    ) {
        if (amountMinor <= 0L) return
        viewModelScope.launch {
            if (existing == null) {
                repository.addTransaction(amountMinor, type, categoryId, timestamp, note, accountId)
            } else {
                repository.updateTransaction(
                    existing.copy(
                        amountMinor = amountMinor,
                        type = type,
                        categoryId = categoryId,
                        accountId = accountId,
                        // The record may have been a transfer before this edit.
                        toAccountId = null,
                        toAmountMinor = null,
                        timestamp = timestamp,
                        note = note,
                    ),
                )
            }
            onSaved()
        }
    }

    /**
     * [existing] null records a new transfer. [toAmountMinor] is what arrived, in [toAccountId]'s
     * currency; for two accounts in one currency the caller passes [amountMinor] again.
     */
    fun saveTransfer(
        existing: TransactionEntity?,
        fromAccountId: String,
        amountMinor: Long,
        toAccountId: String,
        toAmountMinor: Long,
        timestamp: Long,
        note: String?,
        onSaved: () -> Unit,
    ) {
        if (amountMinor <= 0L || toAmountMinor <= 0L || fromAccountId == toAccountId) return
        viewModelScope.launch {
            if (existing == null) {
                repository.addTransfer(fromAccountId, amountMinor, toAccountId, toAmountMinor, timestamp, note)
            } else {
                repository.updateTransaction(
                    existing.copy(
                        amountMinor = amountMinor,
                        type = TransactionType.TRANSFER.storageValue,
                        categoryId = null,
                        accountId = fromAccountId,
                        toAccountId = toAccountId,
                        toAmountMinor = toAmountMinor,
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
