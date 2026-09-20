package dev.depish.money_time

import android.app.Application
import dev.depish.money_time.data.MoneyTimeGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MoneyTimeApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val repository by lazy { MoneyTimeGraph.repository(this) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            repository.seedDefaultCategoriesIfNeeded()
            // Anything entered while the phone was out of range goes out now.
            MoneyTimeGraph.syncManager(this@MoneyTimeApplication).requestPush()
        }
    }
}
