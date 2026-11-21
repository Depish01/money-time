package dev.depish.money_time.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.DefaultAccounts
import dev.depish.money_time.data.DevicePreferences
import dev.depish.money_time.data.FinanceRepository
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.data.watchAccount
import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.parseAmountMinor
import java.time.LocalDate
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val MAX_INTEGER_DIGITS = 9

private val EXPENSE = TransactionType.EXPENSE.storageValue

data class CategoryPickerUi(
    val categories: List<CategoryEntity>,
    val initialIndex: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FinanceViewModel(
    private val repository: FinanceRepository,
    preferences: DevicePreferences,
) : ViewModel() {

    /**
     * The account this entry is booked on: the one the phone set for the watch, unless the user
     * tapped through to another for this one expense. The override is dropped with each new entry,
     * so a one-off payment from another card does not stick.
     */
    private val entryAccountOverride = MutableStateFlow<String?>(null)

    private val activeAccounts: StateFlow<List<AccountEntity>> = repository.accounts
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val entryAccount: StateFlow<AccountEntity?> = combine(
        repository.watchAccount(preferences),
        repository.accounts,
        entryAccountOverride,
    ) { watchAccount, accounts, overrideId ->
        accounts.firstOrNull { it.id == overrideId } ?: watchAccount
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Whether there is anything to switch to; the label is only tappable then. */
    val canSwitchAccount: StateFlow<Boolean> = repository.accounts
        .map { it.size > 1 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Steps to the next active account, in the phone's order, wrapping around. */
    fun nextAccount() {
        val accounts = activeAccounts.value
        if (accounts.size < 2) return
        val index = accounts.indexOfFirst { it.id == entryAccount.value?.id }
        entryAccountOverride.value = accounts[(index + 1).mod(accounts.size)].id
    }

    private val _amountInput = MutableStateFlow("0")
    val amountInput: StateFlow<String> = _amountInput.asStateFlow()

    val expenseCategories: StateFlow<List<CategoryEntity>> = repository.categoriesByType(EXPENSE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val chosenCategoryId = MutableStateFlow<String?>(null)

    /**
     * Null until categories are loaded, so the dial never starts from a wrong position. The dial opens
     * on the category chosen in this session, falling back to the one used in the latest expense.
     */
    val categoryPicker: StateFlow<CategoryPickerUi?> = combine(
        repository.categoriesByType(EXPENSE),
        repository.lastCategoryId(EXPENSE),
        chosenCategoryId,
    ) { categories, lastUsedCategoryId, chosenId ->
        val startCategoryId = chosenId ?: lastUsedCategoryId
        if (categories.isEmpty()) {
            null
        } else {
            CategoryPickerUi(
                categories = categories,
                initialIndex = categories.indexOfFirst { it.id == startCategoryId }.coerceAtLeast(0),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** In the base currency; expenses from foreign-currency accounts are converted at the rates the phone sent. */
    val todayExpenses: StateFlow<ConvertedTotal> = startOfTodayUpdates()
        .flatMapLatest { startOfDay -> repository.convertedTotal(EXPENSE, startOfDay) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ConvertedTotal.ZERO)

    val recentTransactions: StateFlow<List<TransactionUi>> = combine(
        repository.transactions,
        // Archived ones included: an old expense keeps its icon and currency after the phone archives them.
        repository.categoriesIncludingArchived,
        repository.accountsIncludingArchived,
    ) { transactions, categories, accounts ->
        val categoriesById = categories.associateBy { it.id }
        val accountsById = accounts.associateBy { it.id }
        transactions.map { transaction ->
            TransactionUi(
                transaction = transaction,
                category = transaction.categoryId?.let(categoriesById::get),
                currency = accountsById[transaction.accountId]?.currency ?: Currencies.BASE,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onDigit(digit: Char) {
        val current = _amountInput.value
        val decimalIndex = current.indexOf('.')
        if (decimalIndex >= 0 && current.length - decimalIndex > 2) return
        if (current.replace(".", "").length >= MAX_INTEGER_DIGITS) return
        _amountInput.value = if (current == "0") digit.toString() else current + digit
    }

    fun onDecimalPoint() {
        if (!_amountInput.value.contains('.')) {
            _amountInput.value += "."
        }
    }

    fun onBackspace() {
        val current = _amountInput.value
        _amountInput.value = current.dropLast(1).ifEmpty { "0" }
    }

    fun chooseCategory(categoryId: String) {
        chosenCategoryId.value = categoryId
        entryAccountOverride.value = null
        resetAmount()
    }

    fun resetAmount() {
        _amountInput.value = "0"
    }

    /** Kopecks; 0 while nothing valid has been typed. */
    fun currentAmount(): Long = parseAmountMinor(_amountInput.value) ?: 0L

    fun saveExpense(categoryId: String, onSaved: () -> Unit) {
        val amount = currentAmount()
        if (amount <= 0L) return
        viewModelScope.launch {
            val accountId = entryAccount.value?.id ?: DefaultAccounts.DEFAULT_ACCOUNT_ID
            repository.addTransaction(amount, EXPENSE, categoryId, accountId = accountId)
            entryAccountOverride.value = null
            resetAmount()
            onSaved()
        }
    }

    fun deleteTransaction(transaction: TransactionEntity) {
        viewModelScope.launch { repository.deleteTransaction(transaction) }
    }
}

/** Emits the start of the current day, and again right after each midnight. */
private fun startOfTodayUpdates(): Flow<Long> = flow {
    while (true) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        emit(today.atStartOfDay(zone).toInstant().toEpochMilli())
        val nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        delay((nextMidnight - System.currentTimeMillis()).coerceAtLeast(1_000))
    }
}

class FinanceViewModelFactory(
    private val repository: FinanceRepository,
    private val preferences: DevicePreferences,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = FinanceViewModel(repository, preferences) as T
}
