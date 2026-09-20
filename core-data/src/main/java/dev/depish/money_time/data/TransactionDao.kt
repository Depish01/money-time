package dev.depish.money_time.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<TransactionEntity>>

    @Query(
        "SELECT COALESCE(SUM(amount), 0) FROM transactions " +
            "WHERE deleted = 0 AND type = :type AND timestamp >= :fromMillis",
    )
    fun observeTotalSince(type: String, fromMillis: Long): Flow<Double>

    @Query(
        "SELECT categoryId FROM transactions " +
            "WHERE deleted = 0 AND type = :type ORDER BY timestamp DESC LIMIT 1",
    )
    fun observeLastCategoryId(type: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(transaction: TransactionEntity)

    /** Tombstones the row instead of removing it, so the delete can be replicated. */
    @Query("UPDATE transactions SET deleted = 1, synced = 0, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markDeleted(id: String, updatedAt: Long = System.currentTimeMillis())

    // --- sync ---

    /** Everything still to be pushed, tombstones included. */
    @Query("SELECT * FROM transactions WHERE synced = 0")
    suspend fun pendingSync(): List<TransactionEntity>

    @Query("UPDATE transactions SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    /** Applies a row received from the other device. Callers resolve conflicts on [TransactionEntity.updatedAt] first. */
    @Upsert
    suspend fun upsert(transactions: List<TransactionEntity>)

    @Query("SELECT * FROM transactions WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<String>): List<TransactionEntity>
}
