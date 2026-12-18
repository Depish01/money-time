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
import java.time.DayOfWeek
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import dev.depish.money_time.search.JournalFilter
import dev.depish.money_time.search.JournalPeriod
import dev.depish.money_time.stats.StatEntry
import dev.depish.money_time.stats.StatsPeriod
import dev.depish.money_time.stats.StatsScale
import dev.depish.money_time.stats.StatsSummary
import dev.depish.money_time.stats.summarize
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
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

/** [found] is set while a filter is on: what it matched, in place of the month summary. */
data class JournalUi(
    val days: List<DayGroup>,
    val found: FilterResult?,
    /** True until the database has answered, so the screen does not flash "no records" on start. */
    val loading: Boolean = false,
    val latestTransactionDate: LocalDate? = null,
)

data class FilterResult(val count: Int, val expense: ConvertedTotal, val income: ConvertedTotal) {
    val missingCurrencies: Set<String> get() = expense.missingCurrencies + income.missingCurrencies
}

data class MonthSummary(val expense: ConvertedTotal, val income: ConvertedTotal) {
    val balance: ConvertedTotal get() = income - expense

    /** Currencies left out of the totals for lack of a rate. */
    val missingCurrencies: Set<String> get() = expense.missingCurrencies + income.missingCurrencies
}

data class CategoryStat(
    /** Null for records without one (none are booked that way, but old data may hold them). */
    val categoryId: String?,
    val name: String,
    val icon: String,
    val total: ConvertedTotal,
    val count: Int,
    /** Share of the period's total for this type, 0f..1f. Drives the bar width. */
    val share: Float,
)

data class CalendarDay(
    val date: LocalDate,
    val expense: ConvertedTotal,
    val income: ConvertedTotal,
    val hasTransactions: Boolean,
)

data class CalendarUi(
    val month: YearMonth,
    val lastMonth: YearMonth,
    /**
     * Every day of the on-screen grid: the month itself plus the days of the adjacent months that
     * complete its first and last week.
     */
    val days: List<CalendarDay>,
    val expenseTotal: ConvertedTotal,
    val incomeTotal: ConvertedTotal,
) {
    /** Currencies left out of the totals for lack of a rate. */
    val missingCurrencies: Set<String>
        get() = days.flatMap { it.expense.missingCurrencies + it.income.missingCurrencies }.toSet()
}

data class StatsUi(
    val period: StatsPeriod,
    val type: String,
    val summary: StatsSummary,
    val rows: List<CategoryStat>,
    /** False until the database has answered, so the screen does not flash "no records". */
    val loaded: Boolean = true,
)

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

    private val _filter = MutableStateFlow(JournalFilter())

    /** What the journal is narrowed down to. The chips and the search field show it as is. */
    val filter: StateFlow<JournalFilter> = _filter.asStateFlow()

    /**
     * Grouping and filtering happen here rather than in composition, so scrolling never re-buckets
     * the list. The filter is debounced: typing a word must not regroup the whole history per letter.
     */
    @OptIn(FlowPreview::class)
    val journal: StateFlow<JournalUi> = combine(
        repository.allTransactions,
        repository.categoriesIncludingArchived,
        repository.accountsIncludingArchived,
        repository.converter,
        // Only while there is text to type: chips and the initial empty filter apply at once.
        _filter.debounce { if (it.query.isEmpty()) 0L else 200L },
    ) { transactions, categories, accounts, converter, filter ->
        val categoriesById = categories.associateBy { it.id }
        val showAccount = accounts.count { !it.deleted } > 1
        val accountsById = accounts.associateBy { it.id }
        fun total(rows: List<TransactionUi>) =
            converter.total(rows.map { CurrencyAmount(it.currency, it.transaction.amountMinor) })

        val rows = transactions
            .map {
                TransactionUi(
                    transaction = it,
                    category = it.categoryId?.let(categoriesById::get),
                    account = accountsById[it.accountId],
                    toAccount = it.toAccountId?.let(accountsById::get),
                    showAccount = showAccount,
                )
            }
            .filter { row ->
                !filter.isActive || filter.matches(
                    transaction = row.transaction,
                    categoryName = row.category?.name,
                    accountName = row.account?.name,
                    toAccountName = row.toAccount?.name,
                )
            }
        val days = rows
            .groupBy { startOfDay(it.transaction.timestamp) }
            .map { (dayStart, items) ->
                DayGroup(
                    label = formatDayLabel(dayStart),
                    expense = total(items.filter { it.isExpense }),
                    income = total(items.filter { it.isIncome }),
                    items = items,
                )
            }
        JournalUi(
            days = days,
            latestTransactionDate = transactions.latestDate(),
            found = if (filter.isActive) {
                FilterResult(
                    count = rows.size,
                    expense = total(rows.filter { it.isExpense }),
                    income = total(rows.filter { it.isIncome }),
                )
            } else {
                null
            },
        )
    }.stateInWhileSubscribed(JournalUi(emptyList(), found = null, loading = true))

    fun updateFilter(change: (JournalFilter) -> JournalFilter) {
        _filter.value = change(_filter.value)
    }

    fun clearFilter() {
        _filter.value = JournalFilter()
    }

    /** From the statistics: the records behind a category row or a chart bar. */
    fun showInJournal(type: String, period: JournalPeriod, categoryId: String? = null) {
        _filter.value = JournalFilter(type = type, categoryId = categoryId, period = period)
    }

    val monthSummary: StateFlow<MonthSummary> = currentMonthUpdates()
        .flatMapLatest { month ->
            val (from, until) = month.bounds()
            combine(
                repository.convertedTotal(EXPENSE, from, until),
                repository.convertedTotal(INCOME, from, until),
            ) { expense, income -> MonthSummary(expense, income) }
        }
        .stateInWhileSubscribed(MonthSummary(ConvertedTotal.ZERO, ConvertedTotal.ZERO))

    val monthExpensesByCategory: StateFlow<Map<String, ConvertedTotal>?> = combine(
        currentMonthUpdates(),
        repository.allTransactions,
        repository.accountsIncludingArchived,
        repository.converter,
    ) { month, transactions, accounts, converter ->
        val (from, until) = month.bounds()
        val currencyByAccount = accounts.associate { it.id to it.currency }
        transactions.asSequence()
            .filter { it.type == EXPENSE && it.timestamp >= from && it.timestamp < until }
            .mapNotNull { transaction ->
                transaction.categoryId?.let { categoryId ->
                    categoryId to CurrencyAmount(
                        currencyByAccount[transaction.accountId] ?: Currencies.BASE,
                        transaction.amountMinor,
                    )
                }
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, amounts) -> converter.total(amounts) }
    }.flowOn(Dispatchers.Default).stateInWhileSubscribed(null)

    private val _statsPeriod = MutableStateFlow(StatsPeriod.current(StatsScale.MONTH, LocalDate.now()))
    private val _statsType = MutableStateFlow(EXPENSE)

    /**
     * Computed from the records themselves rather than SQL sums: the chart needs a total per day or
     * month, the comparison another range, and each of them converted from several currencies.
     * Off the main thread, since it walks the whole history.
     */
    val stats: StateFlow<StatsUi> = combine(
        combine(_statsPeriod, _statsType, ::Pair),
        repository.allTransactions,
        repository.accountsIncludingArchived,
        repository.categoriesIncludingArchived,
        repository.converter,
    ) { (period, type), transactions, accounts, categories, converter ->
        val currencyByAccount = accounts.associate { it.id to it.currency }
        val entries = transactions
            .filter { it.type == type }
            .map {
                StatEntry(
                    timestamp = it.timestamp,
                    categoryId = it.categoryId,
                    // A record can arrive before its account; it was in the base currency then.
                    currency = currencyByAccount[it.accountId] ?: Currencies.BASE,
                    amountMinor = it.amountMinor,
                )
            }
        val summary = summarize(entries, period, converter, LocalDate.now())
        val categoriesById = categories.associateBy { it.id }
        val total = summary.total.baseMinor
        StatsUi(
            period = period,
            type = type,
            summary = summary,
            rows = summary.categories.map { sum ->
                val category = sum.categoryId?.let(categoriesById::get)
                CategoryStat(
                    categoryId = sum.categoryId,
                    name = category?.name ?: "Без категории",
                    icon = category?.icon.orEmpty(),
                    total = sum.total,
                    count = sum.count,
                    share = if (total > 0L) (sum.total.baseMinor.toDouble() / total).toFloat() else 0f,
                )
            },
        )
    }
        .flowOn(Dispatchers.Default)
        .stateInWhileSubscribed(
            StatsUi(
                period = _statsPeriod.value,
                type = EXPENSE,
                summary = summarize(emptyList(), _statsPeriod.value, CurrencyConverter.EMPTY, LocalDate.now()),
                rows = emptyList(),
                loaded = false,
            ),
        )

    /** Switches between week, month and year, landing on the one with today in it. */
    fun showStatsScale(scale: StatsScale) {
        if (scale != _statsPeriod.value.scale) _statsPeriod.value = StatsPeriod.current(scale, LocalDate.now())
    }

    fun showStatsPeriod(period: StatsPeriod) {
        // Nothing has been booked in the future, so stepping forward stops at today.
        if (!period.range.start.isAfter(LocalDate.now())) _statsPeriod.value = period
    }

    fun showStatsType(type: String) {
        _statsType.value = type
    }

    // --- financial calendar ---

    private val _calendarMonth = MutableStateFlow(YearMonth.now())

    fun shiftCalendarMonth(steps: Int) {
        val displayed = minOf(_calendarMonth.value, calendar.value.lastMonth)
        showCalendarMonth(displayed.plusMonths(steps.toLong()))
    }

    fun showCalendarMonth(month: YearMonth) {
        if (month <= calendar.value.lastMonth) _calendarMonth.value = month
    }

    /**
     * One expense and one income total per day of [calendarMonth], both converted into the base
     * currency. [summarize] walks the whole history, so this runs off the main thread; it reads
     * the same rows the statistics do, at today's rates like every other total.
     */
    val calendar: StateFlow<CalendarUi> = combine(
        _calendarMonth,
        repository.allTransactions,
        repository.accountsIncludingArchived,
        repository.converter,
        currentMonthUpdates(),
    ) { selectedMonth, transactions, accounts, converter, currentMonth ->
        val zone = ZoneId.systemDefault()
        val lastMonth = transactions.latestDate(zone)?.let(YearMonth::from)?.coerceAtLeast(currentMonth)
            ?: currentMonth
        val month = minOf(selectedMonth, lastMonth)
        // Weeks start on Monday, so the grid reaches into the adjacent months and the summary
        // has to cover it; a month grid is at most 42 days, inside the daily-bucket limit.
        val gridStart = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val gridEnd = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val period = StatsPeriod.custom(gridStart, gridEnd)
        val daysWithTransactions = transactions.mapTo(mutableSetOf()) {
            Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate()
        }
        val currencyByAccount = accounts.associate { it.id to it.currency }
        fun entries(type: String) = transactions
            .filter { it.type == type }
            .map {
                StatEntry(
                    timestamp = it.timestamp,
                    categoryId = it.categoryId,
                    // A record can arrive before its account; it was in the base currency then.
                    currency = currencyByAccount[it.accountId] ?: Currencies.BASE,
                    amountMinor = it.amountMinor,
                )
            }
        val today = LocalDate.now(zone)
        val expense = summarize(entries(EXPENSE), period, converter, today, zone)
        val income = summarize(entries(INCOME), period, converter, today, zone)
        val days = expense.bars.zip(income.bars) { bar, incomeBar ->
            val date = bar.range.start
            CalendarDay(date, bar.total, incomeBar.total, hasTransactions = date in daysWithTransactions)
        }
        // The grid borrows days from the adjacent months, but the totals name the visible one.
        val inMonth = days.filter { YearMonth.from(it.date) == month }
        CalendarUi(
            month = month,
            lastMonth = lastMonth,
            days = days,
            expenseTotal = inMonth.fold(ConvertedTotal.ZERO) { acc, day -> acc + day.expense },
            incomeTotal = inMonth.fold(ConvertedTotal.ZERO) { acc, day -> acc + day.income },
        )
    }
        .flowOn(Dispatchers.Default)
        .stateInWhileSubscribed(
            CalendarUi(
                month = _calendarMonth.value,
                lastMonth = _calendarMonth.value,
                days = emptyList(),
                expenseTotal = ConvertedTotal.ZERO,
                incomeTotal = ConvertedTotal.ZERO,
            ),
        )

    /** From the calendar: the records of one day, every type, replacing the current filter. */
    fun showDayInJournal(day: LocalDate) {
        _filter.value = JournalFilter(period = JournalPeriod(day, day))
    }

    suspend fun loadTransaction(id: String): TransactionEntity? = repository.findTransaction(id)

    suspend fun loadRecurring(id: String) = repository.findRecurring(id)

    /** After the editor booked a recurring payment's occurrence [index] itself. */
    fun markRecurringBooked(paymentId: String, index: Int) {
        if (index < 0) return
        viewModelScope.launch { repository.markRecurringBooked(paymentId, index) }
    }

    /** [existing] null means a new record; otherwise the same row is updated in place. */
    fun save(
        existing: TransactionEntity?,
        amountMinor: Long,
        type: String,
        categoryId: String,
        accountId: String,
        timestamp: Long,
        note: String?,
        onError: (() -> Unit)? = null,
        onSaved: () -> Unit,
    ) {
        if (amountMinor <= 0L) return
        viewModelScope.launch {
            try {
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
            } catch (error: Exception) {
                if (error is CancellationException || onError == null) throw error
                onError()
                return@launch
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
        onError: (() -> Unit)? = null,
        onSaved: () -> Unit,
    ) {
        if (amountMinor <= 0L || toAmountMinor <= 0L || fromAccountId == toAccountId) return
        viewModelScope.launch {
            try {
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
            } catch (error: Exception) {
                if (error is CancellationException || onError == null) throw error
                onError()
                return@launch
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

/** The repository delivers active transactions newest first. */
private fun List<TransactionEntity>.latestDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
    firstOrNull()?.let { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }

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
