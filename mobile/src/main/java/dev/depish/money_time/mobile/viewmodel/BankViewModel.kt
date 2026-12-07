package dev.depish.money_time.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.depish.money_time.bank.BankDraftEntity
import dev.depish.money_time.bank.BankNotificationRepository
import dev.depish.money_time.bank.BankRuleEntity
import dev.depish.money_time.bank.CapturedNotificationEntity
import dev.depish.money_time.bank.NotificationParser
import dev.depish.money_time.bank.NotificationText
import dev.depish.money_time.bank.ParseRule
import dev.depish.money_time.bank.ParsedOperation
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.FinanceRepository
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.formatAmount
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A pending draft as the journal shows it. */
data class DraftUi(
    val draft: BankDraftEntity,
    /** The card's account, if it is known yet. */
    val account: AccountEntity?,
    val currency: String,
) {
    val isIncome: Boolean get() = draft.type == TransactionType.INCOME.storageValue
}

data class CardUi(val cardKey: String, val account: AccountEntity?)

/** What the record editor starts from when it books a draft. */
data class EditorPrefill(
    val type: String,
    /** Null when the bank's currency is not the account's: the user types what the account lost. */
    val amountMinor: Long?,
    val categoryId: String?,
    val accountId: String?,
    val timestamp: Long,
    val note: String?,
)

/** One captured notification checked against a rule being built. */
data class RuleCheck(val notification: CapturedNotificationEntity, val result: ParsedOperation?)

class BankViewModel(
    private val bank: BankNotificationRepository,
    private val finance: FinanceRepository,
) : ViewModel() {

    val rules: StateFlow<List<BankRuleEntity>> = bank.rules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val captured: StateFlow<List<CapturedNotificationEntity>> = bank.captured
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cards: StateFlow<List<CardUi>> = combine(bank.cards, finance.accountsIncludingArchived) { cards, accounts ->
        val byId = accounts.associateBy { it.id }
        cards.map { CardUi(it.cardKey, byId[it.accountId]) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val drafts: StateFlow<List<DraftUi>> = combine(
        bank.pendingDrafts,
        bank.cards,
        finance.accountsIncludingArchived,
    ) { drafts, cards, accounts ->
        val accountByCard = cards.associate { it.cardKey to it.accountId }
        val byId = accounts.associateBy { it.id }
        drafts.map { draft ->
            val account = draft.cardKey?.let(accountByCard::get)?.let(byId::get)
            DraftUi(draft, account, draft.currency ?: account?.currency ?: Currencies.BASE)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun dismiss(draftId: String) {
        viewModelScope.launch { bank.dismiss(draftId) }
    }

    suspend fun prefillFor(draftId: String): EditorPrefill? {
        val draft = bank.findDraft(draftId) ?: return null
        val accountId = bank.accountIdFor(draft)
        val account = accountId?.let { id -> finance.allAccounts().firstOrNull { it.id == id } }
        val foreign = draft.currency != null && account != null && draft.currency != account.currency
        val original = formatAmount(draft.amountMinor, draft.currency ?: Currencies.BASE)
        return EditorPrefill(
            type = draft.type,
            amountMinor = if (foreign) null else draft.amountMinor,
            categoryId = bank.suggestedCategoryIds(draft, limit = 1).firstOrNull(),
            accountId = accountId,
            timestamp = draft.postedAt,
            // The bank's figure stays in the note when the account lost a different one.
            note = listOfNotNull(draft.merchant, original.takeIf { foreign }).joinToString(" · ").ifBlank { null },
        )
    }

    fun markBooked(draftId: String, accountId: String) {
        viewModelScope.launch { bank.markBooked(draftId, accountId) }
    }

    // --- rules ---

    suspend fun loadRule(id: String): BankRuleEntity? = bank.findRule(id)

    suspend fun loadCaptured(id: Long): CapturedNotificationEntity? = bank.findCaptured(id)

    /** [rule] applied to every kept notification from [packageName], newest first. */
    suspend fun check(packageName: String, rule: ParseRule): List<RuleCheck> =
        bank.capturedFrom(packageName).map { RuleCheck(it, NotificationParser.parse(rule, it.text)) }

    fun saveRule(rule: BankRuleEntity, onSaved: () -> Unit) {
        viewModelScope.launch {
            bank.saveRule(rule)
            onSaved()
        }
    }

    fun deleteRule(id: String) {
        viewModelScope.launch { bank.deleteRule(id) }
    }

    fun setRuleEnabled(rule: BankRuleEntity, enabled: Boolean) {
        viewModelScope.launch { bank.saveRule(rule.copy(enabled = enabled)) }
    }

    // --- cards ---

    fun bindCard(cardKey: String, accountId: String) {
        viewModelScope.launch { bank.bindCard(cardKey, accountId) }
    }

    fun unbindCard(cardKey: String) {
        viewModelScope.launch { bank.unbindCard(cardKey) }
    }

    companion object {
        fun sampleOf(rule: BankRuleEntity) = NotificationText(rule.sampleTitle, rule.sampleBody)
    }
}

class BankViewModelFactory(
    private val bank: BankNotificationRepository,
    private val finance: FinanceRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = BankViewModel(bank, finance) as T
}
