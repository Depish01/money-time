package dev.depish.money_time.sync

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.FinanceRepository
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.rates.ExchangeRateEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

private const val TAG = "MoneyTimeSync"

/**
 * Phone/watch replication over the Wear Data Layer.
 *
 * The phone is the master and the watch is a quick-entry satellite:
 *  - transactions travel both ways, resolved last-write-wins, with the phone winning exact ties;
 *  - categories travel one way only, from the phone outwards.
 *
 * The role is derived from the device itself rather than from configuration, so the two app
 * modules cannot drift apart. Everything here is safe to call with no watch/phone connected:
 * the Data Layer keeps the items locally and delivers them once the devices see each other.
 */
class SyncManager internal constructor(
    context: Context,
    private val repository: FinanceRepository,
) {
    private val appContext = context.applicationContext
    private val dataClient = Wearable.getDataClient(appContext)
    private val messageClient = Wearable.getMessageClient(appContext)
    private val nodeClient = Wearable.getNodeClient(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pushLock = Mutex()

    @Volatile
    private var cachedLocalNodeId: String? = null

    val isMaster: Boolean =
        !appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)

    /**
     * This node's own id. The Data Layer echoes every DataItem back to its author, so the listener
     * has to recognise its own items and ignore them — otherwise a record would be marked synced
     * before the other device has ever seen it.
     */
    internal suspend fun localNodeId(): String? =
        cachedLocalNodeId ?: runCatching { nodeClient.localNode.await().id }.getOrNull()
            ?.also { cachedLocalNodeId = it }

    /** Fire-and-forget push, used from UI and lifecycle callbacks. */
    fun requestPush() {
        scope.launch {
            runCatching { push() }.onFailure { Log.w(TAG, "push failed", it) }
        }
    }

    suspend fun push() = pushLock.withLock {
        if (isMaster) {
            pushAccounts()
            pushCategories()
            pushRates()
            pushWatchSettings()
        }
        pushTransactions()
    }

    /**
     * Publishes one DataItem per pending transaction. They are *not* marked synced here — that
     * happens when the other device acknowledges them, which is also when they can be dropped.
     */
    private suspend fun pushTransactions() {
        val pending = repository.pendingTransactions()
        for (transaction in pending) {
            val request = PutDataMapRequest.create(SyncPaths.TRANSACTION_PREFIX + transaction.id)
            request.dataMap.putAll(transaction.toDataMap())
            dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await()
        }
        if (pending.isNotEmpty()) Log.d(TAG, "pushed ${pending.size} transaction(s)")
    }

    /**
     * Republishes the master's whole category set, tombstones included, so a watch that connects
     * later still converges. Unchanged items are de-duplicated by the Data Layer and cost nothing.
     */
    private suspend fun pushCategories() {
        val all = repository.allCategories()
        for (category in all) {
            val request = PutDataMapRequest.create(SyncPaths.CATEGORY_PREFIX + category.id)
            request.dataMap.putAll(category.toDataMap())
            dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await()
        }
        repository.markCategoriesSynced(all.map { it.id })
    }

    /**
     * All rates in one item. Republishing unchanged rates is free: the Data Layer drops a put whose
     * content is identical.
     */
    private suspend fun pushRates() {
        val rates = repository.allRates()
        if (rates.isEmpty()) return
        val request = PutDataMapRequest.create(SyncPaths.RATES)
        request.dataMap.putAll(rates.sortedBy { it.currency }.toRatesDataMap())
        dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await()
    }

    /** The phone's settings for the watch, as state in one item; unchanged puts are free. */
    private suspend fun pushWatchSettings() {
        val request = PutDataMapRequest.create(SyncPaths.WATCH_SETTINGS)
        request.dataMap.putAll(watchSettingsDataMap(MoneyTimeGraph.preferences(appContext).currentWatchAccountId()))
        dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await()
    }

    /** Same as [pushCategories]: the whole set as state, archived accounts included. */
    private suspend fun pushAccounts() {
        val all = repository.allAccounts()
        for (account in all) {
            val request = PutDataMapRequest.create(SyncPaths.ACCOUNT_PREFIX + account.id)
            request.dataMap.putAll(account.toDataMap())
            dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await()
        }
        repository.markAccountsSynced(all.map { it.id })
    }

    /**
     * Applies a batch received from the other device and acknowledges the transactions in it.
     * [sourceNodeId] is the node the DataItems came from, taken from their URI authority.
     */
    suspend fun applyIncoming(payload: IncomingBatch, sourceNodeId: String) {
        val transactions = payload.transactions
        val categories = payload.categories
        val accounts = payload.accounts
        val rates = payload.rates

        // Accounts first: an incoming transaction may name an account the watch has not seen yet.
        // Accounts and categories are the master's own state; it never takes them from the satellite.
        if (!isMaster) repository.applyRemoteAccounts(accounts)
        repository.applyRemoteTransactions(transactions, preferRemoteOnTie = !isMaster)
        if (!isMaster) repository.applyRemoteCategories(categories)
        if (!isMaster) repository.applyRemoteRates(rates)
        if (!isMaster && payload.watchSettings != null) {
            MoneyTimeGraph.preferences(appContext).setWatchAccountId(payload.watchSettings.toWatchAccountId())
        }

        if (transactions.isNotEmpty()) {
            val ids = transactions.map { it.id }
            runCatching {
                messageClient.sendMessage(
                    sourceNodeId,
                    SyncPaths.ACK_TRANSACTIONS,
                    ids.joinToString("\n").toByteArray(),
                ).await()
            }.onFailure {
                // The other device keeps its DataItems and retries; nothing is lost.
                Log.w(TAG, "ack failed for ${ids.size} transaction(s)", it)
            }
        }
        Log.d(TAG, "applied ${transactions.size} transaction(s), ${categories.size} category(ies), ${accounts.size} account(s)")
    }

    /** The other device confirmed it stored these, so stop tracking them and clear the outbox. */
    suspend fun onTransactionsAcknowledged(ids: List<String>) {
        if (ids.isEmpty()) return
        repository.markTransactionsSynced(ids)
        val localNodeId = localNodeId() ?: return
        for (id in ids) {
            val uri = Uri.Builder()
                .scheme(PutDataRequest.WEAR_URI_SCHEME)
                .authority(localNodeId)
                .path(SyncPaths.TRANSACTION_PREFIX + id)
                .build()
            runCatching { dataClient.deleteDataItems(uri).await() }
                .onFailure { Log.w(TAG, "could not drop outbox item $id", it) }
        }
    }

    /** Decoded DataItems; kept separate because a [com.google.android.gms.wearable.DataEventBuffer] must be read inside its callback. */
    class IncomingBatch(
        val transactions: List<TransactionEntity>,
        val categories: List<CategoryEntity>,
        val accounts: List<AccountEntity>,
        val rates: List<ExchangeRateEntity> = emptyList(),
        /** Null when the batch carries no settings item; see [SyncPaths.WATCH_SETTINGS]. */
        val watchSettings: com.google.android.gms.wearable.DataMap? = null,
    )

}
