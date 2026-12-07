package dev.depish.money_time.mobile

import android.app.Application
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.mobile.bank.DraftNotifier
import dev.depish.money_time.mobile.recurring.RecurringReminders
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
            repository.seedDefaultsIfNeeded()
            // The phone is the master: this also republishes the authoritative category set.
            MoneyTimeGraph.syncManager(this@MoneyTimeMobileApplication).requestPush()
            // After the push, which must not wait out a network timeout when offline. Rates are needed
            // for totals in foreign currencies; refetched only when 6 hours old, and pushed on arrival.
            MoneyTimeGraph.rateUpdater(this@MoneyTimeMobileApplication).refreshIfStale()
        }
        applicationScope.launch {
            RecurringReminders.notifyDue(this@MoneyTimeMobileApplication)
            RecurringReminders.scheduleNext(this@MoneyTimeMobileApplication)
        }
        // Likewise a draft from a bank notification, booked or dismissed in the journal.
        applicationScope.launch {
            MoneyTimeGraph.bankRepository(this@MoneyTimeMobileApplication).pendingDrafts.collect { drafts ->
                DraftNotifier.dismissSettled(this@MoneyTimeMobileApplication, drafts.map { it.id }.toSet())
            }
        }
        // A payment settled or deleted in the app takes its notification with it.
        applicationScope.launch {
            repository.recurringPayments.collect { RecurringReminders.dismissSettled(this@MoneyTimeMobileApplication, it) }
        }
    }
}
