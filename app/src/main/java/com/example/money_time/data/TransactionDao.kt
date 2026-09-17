package com.example.money_time.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<TransactionEntity>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE type = :type AND timestamp >= :fromMillis")
    fun observeTotalSince(type: String, fromMillis: Long): Flow<Double>

    @Query("SELECT categoryId FROM transactions WHERE type = :type ORDER BY timestamp DESC LIMIT 1")
    fun observeLastCategoryId(type: String): Flow<String?>

    @Insert
    suspend fun insert(transaction: TransactionEntity)

    @Delete
    suspend fun delete(transaction: TransactionEntity)
}
