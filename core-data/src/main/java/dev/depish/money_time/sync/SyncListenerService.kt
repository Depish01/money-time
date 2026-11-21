package dev.depish.money_time.sync

import android.util.Log
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.rates.ExchangeRateEntity
import kotlinx.coroutines.runBlocking

private const val TAG = "MoneyTimeSync"

/**
 * Declared in this library's manifest, so both app modules get it merged in automatically and
 * neither can forget to register it. It runs even when the app is not open, which is the point:
 * an expense entered on the watch has to reach the phone without anyone opening the phone app.
 */
class SyncListenerService : WearableListenerService() {

    private class Incoming(val nodeId: String, val path: String, val dataMap: DataMap)

    override fun onDataChanged(events: DataEventBuffer) {
        // The buffer is released as soon as this callback returns, so everything is copied out first.
        val incoming = events.mapNotNull { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@mapNotNull null
            val item = event.dataItem
            val path = item.uri.path ?: return@mapNotNull null
            val nodeId = item.uri.host ?: return@mapNotNull null
            Incoming(nodeId, path, DataMapItem.fromDataItem(item).dataMap)
        }
        if (incoming.isEmpty()) return

        val syncManager = MoneyTimeGraph.syncManager(this)
        runBlocking {
            // The Data Layer echoes our own items back to us; applying them would mark records
            // synced although the other device has never seen them.
            val localNodeId = syncManager.localNodeId()
            val remote = incoming.filter { it.nodeId != localNodeId }
            if (remote.isEmpty()) return@runBlocking

            val transactions = mutableListOf<TransactionEntity>()
            val categories = mutableListOf<CategoryEntity>()
            val accounts = mutableListOf<AccountEntity>()
            val rates = mutableListOf<ExchangeRateEntity>()
            var watchSettings: DataMap? = null
            for (candidate in remote) {
                when {
                    candidate.path.startsWith(SyncPaths.TRANSACTION_PREFIX) ->
                        candidate.dataMap.toTransaction()?.let(transactions::add)
                    candidate.path.startsWith(SyncPaths.CATEGORY_PREFIX) ->
                        candidate.dataMap.toCategory()?.let(categories::add)
                    candidate.path.startsWith(SyncPaths.ACCOUNT_PREFIX) ->
                        candidate.dataMap.toAccount()?.let(accounts::add)
                    candidate.path == SyncPaths.RATES ->
                        rates += candidate.dataMap.toRates()
                    candidate.path == SyncPaths.WATCH_SETTINGS ->
                        watchSettings = candidate.dataMap
                }
            }
            if (transactions.isEmpty() && categories.isEmpty() && accounts.isEmpty() && rates.isEmpty() && watchSettings == null) {
                return@runBlocking
            }

            syncManager.applyIncoming(
                SyncManager.IncomingBatch(transactions, categories, accounts, rates, watchSettings),
                sourceNodeId = remote.first().nodeId,
            )
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != SyncPaths.ACK_TRANSACTIONS) return
        val ids = String(event.data).split("\n").filter { it.isNotBlank() }
        if (ids.isEmpty()) return
        Log.d(TAG, "acknowledged ${ids.size} transaction(s)")
        runBlocking {
            MoneyTimeGraph.syncManager(this@SyncListenerService).onTransactionsAcknowledged(ids)
        }
    }
}
