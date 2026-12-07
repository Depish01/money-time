package dev.depish.money_time.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** For the queries: a record whose account is unknown counts in the base currency. */
private const val BASE = DefaultAccounts.BASE_CURRENCY

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<TransactionEntity>>

    /** The whole history, newest first: the phone journal scrolls and searches all of it. */
    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    /**
     * One sum per currency, since amounts in different currencies cannot be added up in SQL; the
     * caller converts them (see [dev.depish.money_time.rates.CurrencyConverter]). Sums are in minor
     * units, integer arithmetic in SQLite, so they are exact.
     *
     * Half-open range [fromMillis, untilMillis), so consecutive months never double-count a row.
     * A LEFT JOIN: a record can arrive through the sync before its account does, and must still
     * count — in the base currency, which every record had before accounts existed.
     */
    @Query(
        "SELECT COALESCE(a.currency, '$BASE') AS currency, SUM(t.amountMinor) AS amountMinor " +
            "FROM transactions t LEFT JOIN accounts a ON a.id = t.accountId " +
            "WHERE t.deleted = 0 AND t.type = :type AND t.timestamp >= :fromMillis AND t.timestamp < :untilMillis " +
            "GROUP BY 1",
    )
    fun observeTotalsByCurrency(
        type: String,
        fromMillis: Long,
        untilMillis: Long,
    ): Flow<List<dev.depish.money_time.rates.CurrencyAmount>>

    /** Like [observeTotalsByCurrency], additionally split by category. */
    @Query(
        "SELECT t.categoryId AS categoryId, COALESCE(a.currency, '$BASE') AS currency, " +
            "SUM(t.amountMinor) AS total, COUNT(*) AS count " +
            "FROM transactions t LEFT JOIN accounts a ON a.id = t.accountId " +
            "WHERE t.deleted = 0 AND t.type = :type AND t.timestamp >= :fromMillis AND t.timestamp < :untilMillis " +
            "GROUP BY 1, 2",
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

    /** The newest live record of [type] and [amountMinor] between [from] and [to]: a likely duplicate. */
    @Query(
        "SELECT * FROM transactions WHERE deleted = 0 AND type = :type AND amountMinor = :amountMinor " +
            "AND timestamp BETWEEN :from AND :to ORDER BY timestamp DESC LIMIT 1",
    )
    suspend fun findSimilar(type: String, amountMinor: Long, from: Long, to: Long): TransactionEntity?

    /** The category last used for records with this note, e.g. a shop's name. */
    @Query(
        "SELECT categoryId FROM transactions WHERE deleted = 0 AND type = :type AND note = :note COLLATE NOCASE " +
            "AND categoryId IS NOT NULL ORDER BY timestamp DESC LIMIT 1",
    )
    suspend fun categoryForNote(type: String, note: String): String?

    /** The most used categories of [type] since [since], most used first. */
    @Query(
        "SELECT categoryId FROM transactions WHERE deleted = 0 AND type = :type AND categoryId IS NOT NULL " +
            "AND timestamp >= :since GROUP BY categoryId ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun frequentCategories(type: String, since: Long, limit: Int): List<String>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun findById(id: String): TransactionEntity?

    /**
     * Records on either side of [accountId], deleted ones included: a deleted record can be
     * restored, and it would come back in whatever currency the account has by then.
     */
    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :accountId OR toAccountId = :accountId")
    suspend fun countForAccount(accountId: String): Int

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
