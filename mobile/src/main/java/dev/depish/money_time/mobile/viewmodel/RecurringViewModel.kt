package dev.depish.money_time.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.FinanceRepository
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.recurring.RecurringPaymentEntity
import dev.depish.money_time.recurring.RepeatUnit
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A recurring payment with what its row needs to show. */
data class RecurringUi(
    val payment: RecurringPaymentEntity,
    val category: CategoryEntity?,
    val account: AccountEntity?,
    val currency: String,
    val isDue: Boolean,
) {
    val isIncome: Boolean get() = payment.type == TransactionType.INCOME.storageValue
}

data class RecurringListUi(
    /** Soonest first. */
    val payments: List<RecurringUi> = emptyList(),
    val today: LocalDate = LocalDate.now(),
    val loaded: Boolean = false,
) {
    /** Due today or earlier and not settled: shown on top of the journal. */
    val due: List<RecurringUi> get() = payments.filter { it.isDue }
}

class RecurringViewModel(private val repository: FinanceRepository) : ViewModel() {

    val list: StateFlow<RecurringListUi> = combine(
        repository.recurringPayments,
        repository.categoriesIncludingArchived,
        repository.accountsIncludingArchived,
        todayUpdates(),
    ) { payments, categories, accounts, today ->
        val categoriesById = categories.associateBy { it.id }
        val accountsById = accounts.associateBy { it.id }
        RecurringListUi(
            payments = payments
                .sortedWith(compareBy({ it.nextDue }, { it.title.lowercase() }))
                .map { payment ->
                    val account = accountsById[payment.accountId]
                    RecurringUi(
                        payment = payment,
                        category = categoriesById[payment.categoryId],
                        account = account,
                        currency = account?.currency ?: Currencies.BASE,
                        isDue = payment.isDue(today),
                    )
                },
            today = today,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecurringListUi())

    suspend fun load(id: String): RecurringPaymentEntity? = repository.findRecurring(id)

    fun save(
        existing: RecurringPaymentEntity?,
        title: String,
        amountMinor: Long,
        type: String,
        categoryId: String,
        accountId: String,
        repeat: RepeatUnit,
        nextDate: LocalDate,
        onSaved: () -> Unit,
    ) {
        viewModelScope.launch {
            val payment = if (existing == null) {
                RecurringPaymentEntity(
                    title = title,
                    amountMinor = amountMinor,
                    type = type,
                    categoryId = categoryId,
                    accountId = accountId,
                    repeat = repeat.storageValue,
                    startEpochDay = nextDate.toEpochDay(),
                )
            } else {
                val edited = existing.copy(
                    title = title,
                    amountMinor = amountMinor,
                    type = type,
                    categoryId = categoryId,
                    accountId = accountId,
                )
                if (repeat.storageValue != existing.repeat) {
                    // A new rhythm restarts the count, the same as a new date does.
                    edited.copy(
                        repeat = repeat.storageValue,
                        startEpochDay = nextDate.toEpochDay(),
                        nextIndex = 0,
                        notifiedIndex = -1,
                    )
                } else {
                    edited.rescheduled(nextDate)
                }
            }
            repository.saveRecurring(payment)
            onSaved()
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.deleteRecurring(id) }
    }

    /** Books the due occurrence at the usual amount; a payment without one goes through the editor. */
    fun pay(item: RecurringUi) {
        if (!item.payment.hasFixedAmount) return
        viewModelScope.launch {
            repository.settleRecurring(item.payment.id, item.payment.nextIndex, item.payment.amountMinor)
        }
    }

    fun skip(item: RecurringUi) {
        viewModelScope.launch { repository.settleRecurring(item.payment.id, item.payment.nextIndex, null) }
    }
}

/** Today's date, again right after each midnight, so a payment becomes due without a restart. */
private fun todayUpdates(): Flow<LocalDate> = flow {
    while (true) {
        val now = LocalDateTime.now()
        emit(now.toLocalDate())
        val untilMidnight = java.time.Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay())
        delay(untilMidnight.toMillis().coerceAtLeast(1_000))
    }
}

class RecurringViewModelFactory(private val repository: FinanceRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = RecurringViewModel(repository) as T
}
