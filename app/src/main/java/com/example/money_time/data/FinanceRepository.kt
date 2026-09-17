package com.example.money_time.data

import kotlinx.coroutines.flow.Flow

class FinanceRepository(
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
) {
    val transactions: Flow<List<TransactionEntity>> = transactionDao.observeRecent()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()

    fun categoriesByType(type: String): Flow<List<CategoryEntity>> = categoryDao.observeByType(type)

    fun totalSince(type: String, fromMillis: Long): Flow<Double> =
        transactionDao.observeTotalSince(type, fromMillis)

    fun lastCategoryId(type: String): Flow<String?> = transactionDao.observeLastCategoryId(type)

    suspend fun addTransaction(amount: Double, type: String, categoryId: String) {
        transactionDao.insert(
            TransactionEntity(
                amount = amount,
                type = type,
                categoryId = categoryId,
                timestamp = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteTransaction(transaction: TransactionEntity) {
        transactionDao.delete(transaction)
    }

    suspend fun seedDefaultCategoriesIfNeeded() {
        if (categoryDao.count() == 0) {
            categoryDao.insertAll(DefaultCategories.list())
        }
    }
}
