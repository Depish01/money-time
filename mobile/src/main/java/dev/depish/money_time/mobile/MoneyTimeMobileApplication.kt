package dev.depish.money_time.mobile

import android.app.Application
import dev.depish.money_time.data.MoneyTimeGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MoneyTimeMobileApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val repository by lazy { MoneyTimeGraph.repository(this) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            repository.seedDefaultCategoriesIfNeeded()
            // The phone is the master: this also republishes the authoritative category set.
            MoneyTimeGraph.syncManager(this@MoneyTimeMobileApplication).requestPush()
        }
    }
}
