package dev.depish.money_time.data

import dev.depish.money_time.backup.BackupContents
import dev.depish.money_time.backup.BackupFormat
import dev.depish.money_time.backup.RestorePlan
import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.rates.CurrencyConverter
import dev.depish.money_time.rates.ExchangeRateDao
import dev.depish.money_time.rates.ExchangeRateEntity
import dev.depish.money_time.recurring.RecurringPaymentDao
import dev.depish.money_time.recurring.RecurringPaymentEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** Called after every local write so the sync can push the change out. No-op by default. */
fun interface SyncTrigger {
    fun onLocalChange()
}

class FinanceRepository(
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val accountDao: AccountDao,
    private val exchangeRateDao: ExchangeRateDao,
    private val recurringDao: RecurringPaymentDao,
    private val syncTrigger: SyncTrigger = SyncTrigger {},
) {
    /** The latest records only: enough for the watch, which shows a short list. */
    val transactions: Flow<List<TransactionEntity>> = transactionDao.observeRecent()

    /** Every live record, for the phone journal and its search. */
    val allTransactions: Flow<List<TransactionEntity>> = transactionDao.observeAll()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()

    /** For resolving a transaction's category: archived ones included, see [CategoryDao.observeEverything]. */
    val categoriesIncludingArchived: Flow<List<CategoryEntity>> = categoryDao.observeEverything()

    fun categoriesByType(type: String): Flow<List<CategoryEntity>> = categoryDao.observeByType(type)

    /** Accounts that can be picked for a new record. */
    val accounts: Flow<List<AccountEntity>> = accountDao.observeActive()

    /** Archived included, for naming the accounts of old records. */
    val accountsIncludingArchived: Flow<List<AccountEntity>> = accountDao.observeEverything()

    /** Each account's balance in its own currency; see [AccountDao.observeBalances]. */
    val accountBalances: Flow<List<AccountBalance>> = accountDao.observeBalances()

    /** The cached official rates, and a converter built on them for totals. */
    val exchangeRates: Flow<List<ExchangeRateEntity>> = exchangeRateDao.observeAll()
    val converter: Flow<CurrencyConverter> = exchangeRates.map(::CurrencyConverter)

    /**
     * The [type] total over [fromMillis, untilMillis) in the base currency. Summed per currency in
     * SQL and converted here, so it follows both new records and new rates.
     */
    fun convertedTotal(
        type: String,
        fromMillis: Long,
        untilMillis: Long = Long.MAX_VALUE,
    ): Flow<ConvertedTotal> = combine(
        transactionDao.observeTotalsByCurrency(type, fromMillis, untilMillis),
        converter,
    ) { amounts, converter -> converter.total(amounts) }

    /** Per category and currency; the caller converts, see [CategoryTotal]. */
    fun categoryTotals(type: String, fromMillis: Long, untilMillis: Long): Flow<List<CategoryTotal>> =
        transactionDao.observeTotalsByCategory(type, fromMillis, untilMillis)

    fun lastCategoryId(type: String): Flow<String?> = transactionDao.observeLastCategoryId(type)

    suspend fun findTransaction(id: String): TransactionEntity? = transactionDao.findById(id)

    suspend fun findSimilarTransaction(type: String, amountMinor: Long, from: Long, to: Long): TransactionEntity? =
        transactionDao.findSimilar(type, amountMinor, from, to)

    suspend fun categoryForNote(type: String, note: String): String? = transactionDao.categoryForNote(type, note)

    suspend fun frequentCategoryIds(type: String, since: Long, limit: Int): List<String> =
        transactionDao.frequentCategories(type, since, limit)

    /**
     * [timestamp] is when the money moved and [updatedAt] is when the record was last touched: the
     * phone can book an expense for yesterday, and that must not make the row look stale to the sync.
     */
    suspend fun addTransaction(
        amountMinor: Long,
        type: String,
        categoryId: String,
        timestamp: Long = System.currentTimeMillis(),
        note: String? = null,
        accountId: String = DefaultAccounts.DEFAULT_ACCOUNT_ID,
    ) {
        transactionDao.insert(
            TransactionEntity(
                amountMinor = amountMinor,
                type = type,
                categoryId = categoryId,
                accountId = accountId,
                timestamp = timestamp,
                note = note,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        syncTrigger.onLocalChange()
    }

    /**
     * One row, not a pair of linked expense/income rows: the sync delivers rows one by one, and a
     * pair could arrive half, making money vanish from one account without appearing in the other.
     * [toAmountMinor] is what reached [toAccountId], in its currency — equal to [amountMinor] for
     * accounts in the same currency.
     */
    suspend fun addTransfer(
        fromAccountId: String,
        amountMinor: Long,
        toAccountId: String,
        toAmountMinor: Long,
        timestamp: Long = System.currentTimeMillis(),
        note: String? = null,
    ) {
        require(fromAccountId != toAccountId) { "A transfer needs two different accounts" }
        transactionDao.insert(
            TransactionEntity(
                amountMinor = amountMinor,
                type = TransactionType.TRANSFER.storageValue,
                categoryId = null,
                accountId = fromAccountId,
                toAccountId = toAccountId,
                toAmountMinor = toAmountMinor,
                timestamp = timestamp,
                note = note,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        syncTrigger.onLocalChange()
    }

    /**
     * The single path for editing an existing row. It re-stamps [TransactionEntity.updatedAt] and
     * clears [TransactionEntity.synced] itself, so a caller cannot accidentally save a change that
     * never leaves this device.
     */
    suspend fun updateTransaction(transaction: TransactionEntity) {
        transactionDao.update(
            transaction.copy(updatedAt = System.currentTimeMillis(), synced = false),
        )
        syncTrigger.onLocalChange()
    }

    /** Tombstones the transaction; the row stays until the delete has been synced. */
    suspend fun deleteTransaction(transaction: TransactionEntity) {
        transactionDao.markDeleted(transaction.id)
        syncTrigger.onLocalChange()
    }

    /**
     * Undo for [deleteTransaction]: lifts the tombstone and lets it travel like any other edit.
     * The row is re-read by id rather than taken from the caller, so an undo cannot resurrect a
     * stale copy of a record that was edited in between.
     */
    suspend fun restoreTransaction(id: String) {
        val current = transactionDao.findById(id) ?: return
        updateTransaction(current.copy(deleted = false))
    }

    // --- categories: edited on the phone only, the watch receives them through the sync ---

    /** Appended at the end of the dial; returns the new category's id. */
    suspend fun addCategory(name: String, icon: String, type: String): String {
        val id = "cat_" + UUID.randomUUID().toString()
        categoryDao.insert(
            CategoryEntity(
                id = id,
                name = name,
                icon = icon,
                type = type,
                sortOrder = (categoryDao.maxSortOrder() ?: -1) + 1,
                updatedAt = System.currentTimeMillis(),
                synced = false,
            ),
        )
        syncTrigger.onLocalChange()
        return id
    }

    /** The single path for editing categories; stamps them like [updateTransaction] does. */
    suspend fun updateCategories(categories: List<CategoryEntity>) {
        if (categories.isEmpty()) return
        val now = System.currentTimeMillis()
        categoryDao.update(categories.map { it.copy(updatedAt = now, synced = false) })
        syncTrigger.onLocalChange()
    }

    /**
     * Archiving is a tombstone like a transaction delete, except it is never purged: transactions
     * keep their [TransactionEntity.categoryId], so the row has to stay to give them a name.
     * [archived] false brings the category back.
     */
    suspend fun setCategoryArchived(id: String, archived: Boolean) {
        val current = categoryDao.findById(id) ?: return
        if (current.deleted == archived) return
        updateCategories(listOf(current.copy(deleted = archived)))
    }

    /**
     * [orderedIds] is one type's full list in its new order. The positions that type already
     * occupies are reused, so the other type's order is never touched, and only rows that actually
     * moved are re-stamped — moving one category does not republish all of them.
     */
    suspend fun reorderCategories(orderedIds: List<String>) {
        val byId = categoryDao.findByIds(orderedIds).associateBy { it.id }
        val slots = orderedIds.mapNotNull { byId[it]?.sortOrder }.sorted()
        val changed = orderedIds.filter { it in byId }.mapIndexedNotNull { index, id ->
            val category = byId.getValue(id)
            val slot = slots[index]
            if (category.sortOrder == slot) null else category.copy(sortOrder = slot)
        }
        updateCategories(changed)
    }

    // --- accounts: like categories, edited on the phone only and synced out to the watch ---

    /** Appended at the end of the list; returns the new account's id. */
    suspend fun addAccount(name: String, icon: String, currency: String, openingBalanceMinor: Long): String {
        val id = "acc_" + UUID.randomUUID().toString()
        accountDao.insert(
            AccountEntity(
                id = id,
                name = name,
                icon = icon,
                currency = currency,
                openingBalanceMinor = openingBalanceMinor,
                sortOrder = (accountDao.maxSortOrder() ?: -1) + 1,
                updatedAt = System.currentTimeMillis(),
                deleted = false,
                synced = false,
            ),
        )
        syncTrigger.onLocalChange()
        return id
    }

    /**
     * The single path for editing accounts. Callers must not change [AccountEntity.currency] once
     * the account has records: their amounts are in the old currency and would silently change value.
     */
    suspend fun updateAccounts(accounts: List<AccountEntity>) {
        if (accounts.isEmpty()) return
        val now = System.currentTimeMillis()
        accountDao.update(accounts.map { it.copy(updatedAt = now, synced = false) })
        syncTrigger.onLocalChange()
    }

    /** Whether the account's currency is locked: see [updateAccounts]. */
    suspend fun accountHasRecords(accountId: String): Boolean = transactionDao.countForAccount(accountId) > 0

    /** Archived, never deleted: past records still need the account's name and currency. */
    suspend fun setAccountArchived(id: String, archived: Boolean) {
        val current = accountDao.findById(id) ?: return
        if (current.deleted == archived) return
        updateAccounts(listOf(current.copy(deleted = archived)))
    }

    /** [orderedIds] is the full list of accounts in their new order. */
    suspend fun reorderAccounts(orderedIds: List<String>) {
        val byId = accountDao.findByIds(orderedIds).associateBy { it.id }
        val changed = orderedIds.filter { it in byId }.mapIndexedNotNull { index, id ->
            val account = byId.getValue(id)
            if (account.sortOrder == index) null else account.copy(sortOrder = index)
        }
        updateAccounts(changed)
    }

    // --- recurring payments ---

    val recurringPayments: Flow<List<RecurringPaymentEntity>> = recurringDao.observeAll()

    suspend fun findRecurring(id: String): RecurringPaymentEntity? = recurringDao.findById(id)

    suspend fun saveRecurring(payment: RecurringPaymentEntity) {
        recurringDao.upsert(listOf(payment.copy(updatedAt = System.currentTimeMillis())))
    }

    suspend fun deleteRecurring(id: String) = recurringDao.delete(id, System.currentTimeMillis())

    suspend fun markRecurringNotified(id: String, index: Int) = recurringDao.markNotified(id, index)

    /**
     * Settles occurrence [index] of [paymentId]: books it when [amountMinor] is given, skips it when
     * null (or 0, for a payment without a fixed amount). Does nothing, and returns false, when
     * that occurrence was settled already, so a tap on the notification and one in the journal
     * cannot book it twice.
     *
     * The record is dated the day the payment was due: catching up on a missed month should land in
     * that month. Due today, it gets the current time like any new record.
     */
    suspend fun settleRecurring(
        paymentId: String,
        index: Int,
        amountMinor: Long?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val payment = recurringDao.findById(paymentId) ?: return false
        if (recurringDao.advance(paymentId, index, System.currentTimeMillis()) == 0) return false
        if (amountMinor != null && amountMinor > 0) {
            val due = payment.occurrence(index)
            val now = System.currentTimeMillis()
            val timestamp = if (due == LocalDate.now(zone)) {
                now
            } else {
                due.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
            }
            addTransaction(
                amountMinor = amountMinor,
                type = payment.type,
                categoryId = payment.categoryId,
                timestamp = timestamp,
                note = payment.title,
                accountId = payment.accountId,
            )
        }
        return true
    }

    /**
     * Moves the payment past occurrence [index] after the user booked it through the full editor,
     * which wrote the record itself.
     */
    suspend fun markRecurringBooked(paymentId: String, index: Int) {
        recurringDao.advance(paymentId, index, System.currentTimeMillis())
    }

    // --- backup ---

    /** Everything, archived categories and accounts and deleted transactions included; see [BackupFormat]. */
    suspend fun backupSnapshot(): BackupContents = BackupContents(
        exportedAt = System.currentTimeMillis(),
        accounts = accountDao.all(),
        categories = categoryDao.all(),
        transactions = transactionDao.all(),
        recurring = recurringDao.all(),
    )

    /**
     * Compares against every local row rather than looking the file's ids up: a backup can hold
     * thousands of ids, more than SQLite on API 29 accepts in one `IN (...)` list (999).
     */
    suspend fun planRestore(contents: BackupContents): RestorePlan =
        RestorePlan.of(contents, accountDao.all(), categoryDao.all(), transactionDao.all())

    /**
     * Writes what [planRestore] would, re-planned against the current state in case the sync
     * changed something while the confirmation dialog was open. The upserts are not one
     * transaction, and do not need to be: the merge is idempotent, so restoring again after an
     * interruption completes the job. The rows come in unsynced, so they also reach the watch.
     */
    suspend fun applyRestore(contents: BackupContents): RestorePlan {
        val plan = planRestore(contents)
        if (plan.accounts.isNotEmpty()) accountDao.upsert(plan.accounts)
        if (plan.categories.isNotEmpty()) categoryDao.upsert(plan.categories)
        if (plan.transactions.isNotEmpty()) transactionDao.upsert(plan.transactions)
        // Templates are not synced or counted in the plan; newer wins, as for everything else.
        val localRecurring = recurringDao.all().associateBy { it.id }
        val newerRecurring = contents.recurring.filter { incoming ->
            val local = localRecurring[incoming.id]
            local == null || incoming.updatedAt > local.updatedAt
        }
        if (newerRecurring.isNotEmpty()) recurringDao.upsert(newerRecurring)
        if (!plan.isEmpty) syncTrigger.onLocalChange()
        return plan
    }

    /** The seed lists are identical on both devices, so they are marked synced and never pushed. */
    suspend fun seedDefaultsIfNeeded() {
        if (categoryDao.count() == 0) categoryDao.insertAll(DefaultCategories.list())
        // A database migrated to v4 already has it; a fresh install gets it here.
        if (accountDao.count() == 0) accountDao.insertAll(DefaultAccounts.list())
    }

    // --- used by the Data Layer sync ---

    suspend fun pendingTransactions(): List<TransactionEntity> = transactionDao.pendingSync()

    suspend fun markTransactionsSynced(ids: List<String>) {
        if (ids.isNotEmpty()) transactionDao.markSynced(ids)
    }

    /** Every category, tombstones included: the master publishes its whole set as state. */
    suspend fun allCategories(): List<CategoryEntity> = categoryDao.all()

    suspend fun markCategoriesSynced(ids: List<String>) {
        if (ids.isNotEmpty()) categoryDao.markSynced(ids)
    }

    /** Rates fetched by the phone; pushed to the watch, which never goes online itself. */
    suspend fun saveRates(rates: List<ExchangeRateEntity>) {
        if (rates.isEmpty()) return
        exchangeRateDao.upsert(rates)
        syncTrigger.onLocalChange()
    }

    suspend fun allRates(): List<ExchangeRateEntity> = exchangeRateDao.all()

    /** Satellite only: the phone's rates replace whatever the watch had for those currencies. */
    suspend fun applyRemoteRates(remote: List<ExchangeRateEntity>) {
        if (remote.isNotEmpty()) exchangeRateDao.upsert(remote)
    }

    /** Every account, archived ones included: published as state like the categories. */
    suspend fun allAccounts(): List<AccountEntity> = accountDao.all()

    suspend fun markAccountsSynced(ids: List<String>) {
        if (ids.isNotEmpty()) accountDao.markSynced(ids)
    }

    /**
     * Last-write-wins on [TransactionEntity.updatedAt]. [preferRemoteOnTie] breaks an exact tie and
     * is what makes the phone the master: the watch yields, the phone keeps its own row.
     */
    suspend fun applyRemoteTransactions(remote: List<TransactionEntity>, preferRemoteOnTie: Boolean) {
        if (remote.isEmpty()) return
        val local = transactionDao.findByIds(remote.map { it.id }).associateBy { it.id }
        val winners = remote.filter { incoming ->
            val current = local[incoming.id]
            current == null ||
                incoming.updatedAt > current.updatedAt ||
                (incoming.updatedAt == current.updatedAt && preferRemoteOnTie)
        }
        if (winners.isNotEmpty()) transactionDao.upsert(winners)
    }

    /**
     * Only the satellite calls this: categories flow one way, from the master outwards, so the
     * master's copy is taken as-is. Comparing [CategoryEntity.updatedAt] here would be wrong: each
     * device stamps its seed categories with its own install time, so a watch set up after a seed
     * category was renamed on the phone would reject the rename and keep the old name for good.
     */
    suspend fun applyRemoteCategories(remote: List<CategoryEntity>) {
        if (remote.isNotEmpty()) categoryDao.upsert(remote)
    }

    /** Satellite only, taken as-is for the same reason as [applyRemoteCategories]. */
    suspend fun applyRemoteAccounts(remote: List<AccountEntity>) {
        if (remote.isNotEmpty()) accountDao.upsert(remote)
    }
}
