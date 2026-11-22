package dev.depish.money_time

import android.app.Application
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.tile.ExpensesTileService
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class MoneyTimeApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val repository by lazy { MoneyTimeGraph.repository(this) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            repository.seedDefaultsIfNeeded()
            // Anything entered while the phone was out of range goes out now.
            MoneyTimeGraph.syncManager(this@MoneyTimeApplication).requestPush()
        }
        applicationScope.launch { keepTileFresh() }
    }

    /**
     * Redraws the tile whenever what it shows changes: an expense entered here, one that came from
     * the phone, an edit, a deletion, new rates. Everything on the tile falls in the current month,
     * so watching the month's total is enough; the tile itself rolls over at midnight.
     */
    private suspend fun keepTileFresh() {
        val zone = ZoneId.systemDefault()
        val startOfMonth = LocalDate.now(zone).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        repository.convertedTotal(TransactionType.EXPENSE.storageValue, startOfMonth)
            .distinctUntilChanged()
            // The first value is what the tile already shows.
            .drop(1)
            .collect { ExpensesTileService.requestUpdate(this) }
    }
}
