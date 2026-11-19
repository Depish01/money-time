package dev.depish.money_time.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<TransactionEntity>>

    /** Sums are in kopecks: integer arithmetic in SQLite, so they are exact. */
    @Query(
        "SELECT COALESCE(SUM(amountMinor), 0) FROM transactions " +
            "WHERE deleted = 0 AND type = :type AND timestamp >= :fromMillis",
    )
    fun observeTotalSince(type: String, fromMillis: Long): Flow<Long>

    /** Half-open range [fromMillis, untilMillis), so consecutive months never double-count a row. */
    @Query(
        "SELECT COALESCE(SUM(amountMinor), 0) FROM transactions " +
            "WHERE deleted = 0 AND type = :type AND timestamp >= :fromMillis AND timestamp < :untilMillis",
    )
    fun observeTotalBetween(type: String, fromMillis: Long, untilMillis: Long): Flow<Long>

    @Query(
        "SELECT categoryId, SUM(amountMinor) AS total, COUNT(*) AS count FROM transactions " +
            "WHERE deleted = 0 AND type = :type AND timestamp >= :fromMillis AND timestamp < :untilMillis " +
            "GROUP BY categoryId ORDER BY total DESC",
    )
    fun observeTotalsByCategory(
        type: String,
        fromMillis: Long,
        untilMillis: Long,
    ): Flow<List<CategoryTotal>>

    @Query(
        "SELECT categoryId FROM transactions " +
            "WHERE deleted = 0 AND type = :type ORDER BY timestamp DESC LIMIT 1",
    )
    fun observeLastCategoryId(type: String): Flow<String?>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun findById(id: String): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(transaction: TransactionEntity)

    /** Callers go through the repository, which bumps `updatedAt` and clears `synced`. */
    @Update
    suspend fun update(transaction: TransactionEntity)

    /** Tombstones the row instead of removing it, so the delete can be replicated. */
    @Query("UPDATE transactions SET deleted = 1, synced = 0, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markDeleted(id: String, updatedAt: Long = System.currentTimeMillis())

    /** Every row, tombstones included: backups carry deletes, so an old file cannot revive a record. */
    @Query("SELECT * FROM transactions")
    suspend fun all(): List<TransactionEntity>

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
