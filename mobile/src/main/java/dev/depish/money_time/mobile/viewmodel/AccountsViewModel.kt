package dev.depish.money_time.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.FinanceRepository
import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.rates.CurrencyAmount
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** An account with its balance: [balanceMinor] in the account's own currency, [inBase] converted. */
data class AccountUi(
    val account: AccountEntity,
    val balanceMinor: Long,
    /** Null for a base-currency account (nothing to convert) or when there is no rate. */
    val inBase: Long?,
)

data class AccountsUi(
    val active: List<AccountUi>,
    val archived: List<AccountUi>,
    /** Active accounts only: an archived account is closed, whatever is left on it. */
    val total: ConvertedTotal,
)

/**
 * The accounts tab and the account editor. Kept apart from [MobileFinanceViewModel], which is
 * about records; it shares the repository and therefore the same live data.
 */
class AccountsViewModel(private val repository: FinanceRepository) : ViewModel() {

    val accounts: StateFlow<AccountsUi> = combine(
        repository.accountsIncludingArchived,
        repository.accountBalances,
        repository.converter,
    ) { accounts, balances, converter ->
        val balanceById = balances.associate { it.accountId to it.balanceMinor }
        val rows = accounts.map { account ->
            val balance = balanceById[account.id] ?: account.openingBalanceMinor
            AccountUi(
                account = account,
                balanceMinor = balance,
                inBase = if (account.currency == Currencies.BASE) null else converter.toBase(balance, account.currency),
            )
        }
        val active = rows.filterNot { it.account.deleted }
        AccountsUi(
            active = active,
            archived = rows.filter { it.account.deleted },
            total = converter.total(active.map { CurrencyAmount(it.account.currency, it.balanceMinor) }),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountsUi(emptyList(), emptyList(), ConvertedTotal.ZERO))

    /** Whether the editor may still change the account's currency; see [FinanceRepository.updateAccounts]. */
    suspend fun hasRecords(accountId: String): Boolean = repository.accountHasRecords(accountId)

    /** [existing] null creates an account at the end of the list. */
    fun saveAccount(
        existing: AccountEntity?,
        name: String,
        icon: String,
        currency: String,
        openingBalanceMinor: Long,
        onSaved: () -> Unit,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            if (existing == null) {
                repository.addAccount(trimmed, icon, currency, openingBalanceMinor)
            } else {
                // The currency is re-checked here, not only in the editor: records could have
                // arrived from the watch while the editor was open.
                val safeCurrency = if (repository.accountHasRecords(existing.id)) existing.currency else currency
                repository.updateAccounts(
                    listOf(
                        existing.copy(
                            name = trimmed,
                            icon = icon,
                            currency = safeCurrency,
                            openingBalanceMinor = openingBalanceMinor,
                        ),
                    ),
                )
            }
            onSaved()
        }
    }

    fun setArchived(accountId: String, archived: Boolean) {
        viewModelScope.launch { repository.setAccountArchived(accountId, archived) }
    }

    /** One place up ([offset] -1) or down (+1) among the active accounts. */
    fun move(accountId: String, offset: Int) {
        val current = accounts.value.active.map { it.account.id }
        val from = current.indexOf(accountId)
        val to = from + offset
        if (from < 0 || to !in current.indices) return
        val reordered = current.toMutableList().apply { add(to, removeAt(from)) }
        // Archived accounts keep their slots after the active ones.
        viewModelScope.launch { repository.reorderAccounts(reordered + accounts.value.archived.map { it.account.id }) }
    }
}

class AccountsViewModelFactory(private val repository: FinanceRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AccountsViewModel(repository) as T
}
