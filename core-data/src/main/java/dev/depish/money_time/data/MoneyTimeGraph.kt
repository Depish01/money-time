package dev.depish.money_time.data

import android.content.Context
import dev.depish.money_time.rates.ExchangeRateUpdater
import dev.depish.money_time.sync.SyncManager

/**
 * The shared object graph. Both app modules and the sync service resolve the same instances from
 * here, so the database, the repository and the sync all agree on one state per process.
 */
object MoneyTimeGraph {

    @Volatile
    private var repository: FinanceRepository? = null

    @Volatile
    private var syncManager: SyncManager? = null

    fun repository(context: Context): FinanceRepository =
        repository ?: synchronized(this) {
            repository ?: run {
                val appContext = context.applicationContext
                val database = AppDatabase.getInstance(appContext)
                FinanceRepository(
                    database.transactionDao(),
                    database.categoryDao(),
                    database.accountDao(),
                    database.exchangeRateDao(),
                    database.recurringPaymentDao(),
                ) {
                    // Resolved lazily: the sync manager needs the repository that is being built here.
                    syncManager(appContext).requestPush()
                }.also { repository = it }
            }
        }

    @Volatile
    private var preferences: DevicePreferences? = null

    fun preferences(context: Context): DevicePreferences =
        preferences ?: synchronized(this) {
            preferences ?: DevicePreferences(context).also { preferences = it }
        }

    @Volatile
    private var bankRepository: dev.depish.money_time.bank.BankNotificationRepository? = null

    /** Phone only: reading bank notifications. */
    fun bankRepository(context: Context): dev.depish.money_time.bank.BankNotificationRepository =
        bankRepository ?: synchronized(this) {
            bankRepository ?: dev.depish.money_time.bank.BankNotificationRepository(
                AppDatabase.getInstance(context.applicationContext).bankDao(),
                repository(context),
            ).also { bankRepository = it }
        }

    @Volatile
    private var rateUpdater: ExchangeRateUpdater? = null

    /** Phone only; the watch receives rates through the sync. */
    fun rateUpdater(context: Context): ExchangeRateUpdater =
        rateUpdater ?: synchronized(this) {
            rateUpdater ?: ExchangeRateUpdater(repository(context)).also { rateUpdater = it }
        }

    fun syncManager(context: Context): SyncManager =
        syncManager ?: synchronized(this) {
            syncManager ?: SyncManager(context.applicationContext, repository(context))
                .also { syncManager = it }
        }
}
