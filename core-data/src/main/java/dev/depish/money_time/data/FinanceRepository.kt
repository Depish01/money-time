package dev.depish.money_time.data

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

    fun categoriesByType(type: String): Flow<List<CategoryEntity>> = categoryDao.observeByType(type)

    fun totalSince(type: String, fromMillis: Long): Flow<Double> =
        transactionDao.observeTotalSince(type, fromMillis)

    fun lastCategoryId(type: String): Flow<String?> = transactionDao.observeLastCategoryId(type)

    suspend fun addTransaction(amount: Double, type: String, categoryId: String) {
        val now = System.currentTimeMillis()
        transactionDao.insert(
            TransactionEntity(
                amount = amount,
                type = type,
                categoryId = categoryId,
                timestamp = now,
                updatedAt = now,
            ),
        )
        syncTrigger.onLocalChange()
    }

    /** Tombstones the transaction; the row stays until the delete has been synced. */
    suspend fun deleteTransaction(transaction: TransactionEntity) {
        transactionDao.markDeleted(transaction.id)
        syncTrigger.onLocalChange()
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

    /** Only the satellite calls this: categories flow one way, from the master outwards. */
    suspend fun applyRemoteCategories(remote: List<CategoryEntity>) {
        if (remote.isEmpty()) return
        val local = categoryDao.findByIds(remote.map { it.id }).associateBy { it.id }
        val winners = remote.filter { incoming ->
            val current = local[incoming.id]
            current == null || incoming.updatedAt >= current.updatedAt
        }
        if (winners.isNotEmpty()) categoryDao.upsert(winners)
    }
}
