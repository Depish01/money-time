package dev.depish.money_time.bank

import dev.depish.money_time.data.FinanceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Turns bank notifications into drafts the user books with one tap. Nothing is booked without
 * them: banks also announce reversals, refunds and holds, and a wrong guess in the books is worse
 * than a tap.
 */
class BankNotificationRepository(
    private val dao: BankDao,
    private val finance: FinanceRepository,
) {
    val rules: Flow<List<BankRuleEntity>> = dao.observeRules()
    val captured: Flow<List<CapturedNotificationEntity>> = dao.observeCaptured()
    val pendingDrafts: Flow<List<BankDraftEntity>> = dao.observePending()
    val cards: Flow<List<CardAccountEntity>> = dao.observeCards()

    /**
     * Handles one posted notification. Returns the draft to announce: a new one, or one that just
     * learned its merchant from a second notification about the same payment. Null otherwise.
     */
    suspend fun onNotification(
        packageName: String,
        appLabel: String,
        title: String,
        body: String,
        postedAt: Long,
    ): BankDraftEntity? {
        val text = NotificationText(title, body)
        if (!NotificationParser.hasAmount(text)) return null
        if (dao.countSameCaptured(packageName, title, body, postedAt - REPOST_WINDOW_MILLIS) == 0) {
            dao.insertCaptured(CapturedNotificationEntity(0, packageName, appLabel, title, body, postedAt))
            dao.pruneCaptured(System.currentTimeMillis() - KEEP_CAPTURED_MILLIS, KEEP_CAPTURED_COUNT)
        }
        val operation = dao.enabledRules(packageName)
            .firstNotNullOfOrNull { NotificationParser.parse(it.rule, text) }
            ?: return null
        return addDraft(packageName, operation, postedAt, text.full.hashCode())
    }

    /** A notification Android hid from us, see [CapturedNotificationEntity.hidden]. */
    suspend fun onHidden(packageName: String, appLabel: String, postedAt: Long) {
        // One mark per app, with the time of the latest: the settings only need to know it is still happening.
        if (dao.touchHidden(packageName, postedAt) > 0) return
        dao.insertCaptured(CapturedNotificationEntity(0, packageName, appLabel, "", "", postedAt, hidden = true))
        dao.pruneCaptured(System.currentTimeMillis() - KEEP_CAPTURED_MILLIS, KEEP_CAPTURED_COUNT)
    }

    private suspend fun addDraft(
        packageName: String,
        operation: ParsedOperation,
        postedAt: Long,
        textHash: Int,
    ): BankDraftEntity? {
        val nearby = dao.draftsBetween(postedAt - MERGE_WINDOW_MILLIS, postedAt + MERGE_WINDOW_MILLIS)
        // The same notification posted again, as apps do when they update one.
        if (nearby.any { it.packageName == packageName && it.textHash == textHash }) return null

        // Paying by phone, the bank and Samsung Wallet both announce the payment: one draft, which
        // takes the card from one and the shop from the other.
        val twin = nearby.firstOrNull {
            it.packageName != packageName && it.amountMinor == operation.amountMinor && it.type == operation.type &&
                (it.currency == null || operation.currency == null || it.currency == operation.currency)
        }
        if (twin != null) {
            learnSameCard(twin.cardKey, operation.cardKey)
            val merged = twin.copy(merchant = twin.merchant ?: operation.merchant, cardKey = twin.cardKey ?: operation.cardKey)
            if (merged == twin) return null
            dao.upsertDraft(merged)
            return merged.takeIf { it.status == DraftStatus.PENDING.storageValue }
        }

        val duplicate = finance.findSimilarTransaction(
            operation.type,
            operation.amountMinor,
            postedAt - DUPLICATE_WINDOW_MILLIS,
            postedAt + DUPLICATE_WINDOW_MILLIS,
        )
        val draft = BankDraftEntity(
            packageName = packageName,
            amountMinor = operation.amountMinor,
            currency = operation.currency,
            type = operation.type,
            cardKey = operation.cardKey,
            merchant = operation.merchant,
            postedAt = postedAt,
            textHash = textHash,
            duplicateOfId = duplicate?.id,
        )
        dao.upsertDraft(draft)
        dao.pruneDrafts(System.currentTimeMillis() - KEEP_SETTLED_MILLIS)
        return draft
    }

    /** Two names for one card ("8040" from the bank, its name from Wallet): one knows the account, so does the other now. */
    private suspend fun learnSameCard(first: String?, second: String?) {
        if (first == null || second == null || first == second) return
        val firstAccount = dao.accountFor(first)
        val secondAccount = dao.accountFor(second)
        when {
            firstAccount != null && secondAccount == null -> dao.bindCard(CardAccountEntity(second, firstAccount))
            secondAccount != null && firstAccount == null -> dao.bindCard(CardAccountEntity(first, secondAccount))
        }
    }

    suspend fun findDraft(id: String): BankDraftEntity? = dao.findDraft(id)

    suspend fun accountIdFor(draft: BankDraftEntity): String? = draft.cardKey?.let { dao.accountFor(it) }

    /**
     * Whether the draft can be booked straight from the notification: the card's account is known
     * and holds the currency the bank named. Otherwise it needs the editor.
     */
    suspend fun canBookDirectly(draft: BankDraftEntity): Boolean {
        val accountId = accountIdFor(draft) ?: return false
        val account = finance.allAccounts().firstOrNull { it.id == accountId && !it.deleted } ?: return false
        return draft.currency == null || draft.currency == account.currency
    }

    /**
     * Up to [limit] category ids, likeliest first: the one last used for this shop, then the most
     * used lately, then the rest in the user's order.
     */
    suspend fun suggestedCategoryIds(draft: BankDraftEntity, limit: Int): List<String> {
        val active = finance.categoriesByType(draft.type).first().map { it.id }
        val byShop = draft.merchant?.let { finance.categoryForNote(draft.type, it) }
        val frequent = finance.frequentCategoryIds(
            draft.type,
            System.currentTimeMillis() - FREQUENT_WINDOW_MILLIS,
            limit + 1,
        )
        return (listOfNotNull(byShop) + frequent + active).distinct().filter { it in active }.take(limit)
    }

    /** One tap in the notification. False if it was settled already or cannot be booked directly. */
    suspend fun book(draftId: String, categoryId: String): Boolean {
        val draft = dao.findDraft(draftId) ?: return false
        if (!canBookDirectly(draft)) return false
        val accountId = accountIdFor(draft) ?: return false
        if (dao.settleDraft(draftId, DraftStatus.BOOKED.storageValue) == 0) return false
        finance.addTransaction(
            amountMinor = draft.amountMinor,
            type = draft.type,
            categoryId = categoryId,
            timestamp = draft.postedAt,
            note = draft.merchant,
            accountId = accountId,
        )
        return true
    }

    /** The editor booked it on [accountId], which from now on is the card's account. */
    suspend fun markBooked(draftId: String, accountId: String) {
        val draft = dao.findDraft(draftId) ?: return
        dao.settleDraft(draftId, DraftStatus.BOOKED.storageValue)
        draft.cardKey?.let { dao.bindCard(CardAccountEntity(it, accountId)) }
    }

    suspend fun dismiss(draftId: String) {
        dao.settleDraft(draftId, DraftStatus.DISMISSED.storageValue)
    }

    // --- rules and cards, from the settings ---

    suspend fun findRule(id: String): BankRuleEntity? = dao.findRule(id)

    suspend fun saveRule(rule: BankRuleEntity) = dao.upsertRule(rule)

    suspend fun deleteRule(id: String) = dao.deleteRule(id)

    suspend fun findCaptured(id: Long): CapturedNotificationEntity? = dao.findCaptured(id)

    suspend fun capturedFrom(packageName: String): List<CapturedNotificationEntity> = dao.capturedFrom(packageName)

    suspend fun bindCard(cardKey: String, accountId: String) = dao.bindCard(CardAccountEntity(cardKey, accountId))

    suspend fun unbindCard(cardKey: String) = dao.unbindCard(cardKey)

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 24 * 60 * MINUTE
        const val REPOST_WINDOW_MILLIS = 2 * MINUTE
        const val MERGE_WINDOW_MILLIS = 3 * MINUTE
        const val DUPLICATE_WINDOW_MILLIS = 10 * MINUTE
        const val KEEP_CAPTURED_MILLIS = 14 * DAY
        const val KEEP_CAPTURED_COUNT = 100
        const val KEEP_SETTLED_MILLIS = 30 * DAY
        const val FREQUENT_WINDOW_MILLIS = 60 * DAY
    }
}
