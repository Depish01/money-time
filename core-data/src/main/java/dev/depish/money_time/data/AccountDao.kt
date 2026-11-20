package dev.depish.money_time.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE deleted = 0 ORDER BY sortOrder")
    fun observeActive(): Flow<List<AccountEntity>>

    /** Archived included: old transactions still name them. */
    @Query("SELECT * FROM accounts ORDER BY sortOrder")
    fun observeEverything(): Flow<List<AccountEntity>>

    /**
     * Opening balance plus every live record on the account. A transfer leaves its source with
     * `amountMinor` and arrives at its target with `toAmountMinor` — two numbers, because the two
     * accounts may hold different currencies. Expenses and outgoing transfers both subtract, hence
     * the ELSE branch.
     */
    @Query(
        """
        SELECT a.id AS accountId,
            a.openingBalanceMinor
            + COALESCE((SELECT SUM(CASE t.type WHEN 'income' THEN t.amountMinor ELSE -t.amountMinor END)
                FROM transactions t WHERE t.deleted = 0 AND t.accountId = a.id), 0)
            + COALESCE((SELECT SUM(t.toAmountMinor)
                FROM transactions t WHERE t.deleted = 0 AND t.type = 'transfer' AND t.toAccountId = a.id), 0)
            AS balanceMinor
        FROM accounts a
        """,
    )
    fun observeBalances(): Flow<List<AccountBalance>>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int

    @Query("SELECT MAX(sortOrder) FROM accounts")
    suspend fun maxSortOrder(): Int?

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun findById(id: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(account: AccountEntity)

    /** Callers go through the repository, which bumps `updatedAt` and clears `synced`. */
    @Update
    suspend fun update(accounts: List<AccountEntity>)

    // --- sync and backup ---

    @Query("SELECT * FROM accounts")
    suspend fun all(): List<AccountEntity>

    @Query("UPDATE accounts SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Upsert
    suspend fun upsert(accounts: List<AccountEntity>)

    @Query("SELECT * FROM accounts WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<String>): List<AccountEntity>
}
