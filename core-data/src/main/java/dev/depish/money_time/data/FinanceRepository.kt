package dev.depish.money_time.data

import dev.depish.money_time.backup.BackupContents
import dev.depish.money_time.backup.BackupFormat
import dev.depish.money_time.backup.RestorePlan
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** Called after every local write so the sync can push the change out. No-op by default. */
fun interface SyncTrigger {
    fun onLocalChange()
}

class FinanceRepository(
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val syncTrigger: SyncTrigger = SyncTrigger {},
) {
    val transactions: Flow<List<TransactionEntity>> = transactionDao.observeRecent()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()

    /** For resolving a transaction's category: archived ones included, see [CategoryDao.observeEverything]. */
    val categoriesIncludingArchived: Flow<List<CategoryEntity>> = categoryDao.observeEverything()

    fun categoriesByType(type: String): Flow<List<CategoryEntity>> = categoryDao.observeByType(type)

    fun totalSince(type: String, fromMillis: Long): Flow<Long> =
        transactionDao.observeTotalSince(type, fromMillis)

    fun totalBetween(type: String, fromMillis: Long, untilMillis: Long): Flow<Long> =
        transactionDao.observeTotalBetween(type, fromMillis, untilMillis)

    fun categoryTotals(type: String, fromMillis: Long, untilMillis: Long): Flow<List<CategoryTotal>> =
        transactionDao.observeTotalsByCategory(type, fromMillis, untilMillis)

    fun lastCategoryId(type: String): Flow<String?> = transactionDao.observeLastCategoryId(type)

    suspend fun findTransaction(id: String): TransactionEntity? = transactionDao.findById(id)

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
    ) {
        transactionDao.insert(
            TransactionEntity(
                amountMinor = amountMinor,
                type = type,
                categoryId = categoryId,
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

    // --- backup ---

    /** Everything, archived categories and deleted transactions included; see [BackupFormat]. */
    suspend fun backupSnapshot(): BackupContents = BackupContents(
        exportedAt = System.currentTimeMillis(),
        categories = categoryDao.all(),
        transactions = transactionDao.all(),
    )

    /**
     * Compares against every local row rather than looking the file's ids up: a backup can hold
     * thousands of ids, more than SQLite on API 29 accepts in one `IN (...)` list (999).
     */
    suspend fun planRestore(contents: BackupContents): RestorePlan =
        RestorePlan.of(contents, categoryDao.all(), transactionDao.all())

    /**
     * Writes what [planRestore] would, re-planned against the current state in case the sync
     * changed something while the confirmation dialog was open. The two upserts are not one
     * transaction, and do not need to be: the merge is idempotent, so restoring again after an
     * interruption completes the job. The rows come in unsynced, so they also reach the watch.
     */
    suspend fun applyRestore(contents: BackupContents): RestorePlan {
        val plan = planRestore(contents)
        if (plan.categories.isNotEmpty()) categoryDao.upsert(plan.categories)
        if (plan.transactions.isNotEmpty()) transactionDao.upsert(plan.transactions)
        if (!plan.isEmpty) syncTrigger.onLocalChange()
        return plan
    }

    suspend fun seedDefaultCategoriesIfNeeded() {
        if (categoryDao.count() == 0) {
            // The seed list is identical on both devices, so it is marked synced and never pushed.
            categoryDao.insertAll(DefaultCategories.list())
        }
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
}
