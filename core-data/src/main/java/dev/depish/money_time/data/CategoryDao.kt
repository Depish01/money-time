package dev.depish.money_time.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE deleted = 0 ORDER BY sortOrder")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE deleted = 0 AND type = :type ORDER BY sortOrder")
    fun observeByType(type: String): Flow<List<CategoryEntity>>

    /**
     * Archived ones included. Old transactions keep pointing at an archived category, and they
     * must still show its name and icon instead of "Без категории".
     */
    @Query("SELECT * FROM categories ORDER BY sortOrder")
    fun observeEverything(): Flow<List<CategoryEntity>>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Query("SELECT MAX(sortOrder) FROM categories")
    suspend fun maxSortOrder(): Int?

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun findById(id: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity)

    /** Callers go through the repository, which bumps `updatedAt` and clears `synced`. */
    @Update
    suspend fun update(categories: List<CategoryEntity>)

    // --- sync ---

    @Query("SELECT * FROM categories")
    suspend fun all(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE synced = 0")
    suspend fun pendingSync(): List<CategoryEntity>

    @Query("UPDATE categories SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Upsert
    suspend fun upsert(categories: List<CategoryEntity>)

    @Query("SELECT * FROM categories WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<String>): List<CategoryEntity>
}
