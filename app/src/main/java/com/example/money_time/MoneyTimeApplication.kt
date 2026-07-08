package com.example.money_time

import android.app.Application
import com.example.money_time.data.AppDatabase
import com.example.money_time.data.FinanceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MoneyTimeApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database by lazy { AppDatabase.getInstance(this) }

    val repository by lazy { FinanceRepository(database.transactionDao(), database.categoryDao()) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            repository.seedDefaultCategoriesIfNeeded()
        }
    }
}
