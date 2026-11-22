package dev.depish.money_time.mobile.recurring

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.format.formatDueDate
import dev.depish.money_time.mobile.MainActivity
import dev.depish.money_time.mobile.R
import dev.depish.money_time.recurring.RecurringPaymentEntity
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Announces recurring payments on the day they are due. One notification per payment, with
 * "Оплачено" and "Пропустить" right in it; Android mirrors it to the watch with the same buttons.
 *
 * A check runs every morning through WorkManager, which survives reboots, and whenever the app
 * starts, so a payment created for today or missed while the phone was off is not left silent.
 */
object RecurringReminders {

    private const val CHANNEL_ID = "recurring"
    private const val WORK_NAME = "recurring-check"
    private const val TAG_PREFIX = "recurring:"
    private const val NOTIFICATION_ID = 1

    /** Morning: after the night, before the working day. */
    private val CHECK_TIME: LocalTime = LocalTime.of(9, 0)

    /** Plans the next morning check, replacing any planned one. */
    fun scheduleNext(context: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(CHECK_TIME)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = OneTimeWorkRequestBuilder<RecurringCheckWorker>()
            .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * Notifies about every due payment that has not been announced yet. Before [CHECK_TIME] a
     * payment due today waits for the morning check: nobody wants a reminder at 2 a.m.
     */
    suspend fun notifyDue(context: Context) {
        val repository = MoneyTimeGraph.repository(context)
        val now = LocalDateTime.now()
        val payments = repository.recurringPayments.first()
        val due = payments.filter { payment ->
            payment.notifiedIndex < payment.nextIndex &&
                (payment.nextDue.isBefore(now.toLocalDate()) ||
                    (payment.nextDue == now.toLocalDate() && !now.toLocalTime().isBefore(CHECK_TIME)))
        }
        if (due.isEmpty() || !canNotify(context)) return
        ensureChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val accounts = repository.accountsIncludingArchived.first().associateBy { it.id }
        due.forEach { payment ->
            val currency = accounts[payment.accountId]?.currency ?: dev.depish.money_time.format.Currencies.BASE
            // Marked first: the app dismisses notifications of payments not marked as announced.
            repository.markRecurringNotified(payment.id, payment.nextIndex)
            manager.notify(TAG_PREFIX + payment.id, NOTIFICATION_ID, build(context, payment, currency))
        }
    }

    /**
     * Removes notifications of payments that were settled or deleted elsewhere, for instance in the
     * journal. [payments] is the current live list.
     */
    fun dismissSettled(context: Context, payments: List<RecurringPaymentEntity>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val waiting = payments.filter { it.notifiedIndex >= it.nextIndex }.map { TAG_PREFIX + it.id }.toSet()
        manager.activeNotifications
            .filter { it.tag?.startsWith(TAG_PREFIX) == true && it.tag !in waiting }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    fun dismiss(context: Context, paymentId: String) {
        context.getSystemService(NotificationManager::class.java).cancel(TAG_PREFIX + paymentId, NOTIFICATION_ID)
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Регулярные платежи", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Напоминание в день платежа: оплатить или пропустить" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun build(context: Context, payment: RecurringPaymentEntity, currency: String) =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                if (payment.hasFixedAmount) "${payment.title} — ${formatAmount(payment.amountMinor, currency)}" else payment.title,
            )
            .setContentText(dueText(payment))
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .apply {
                if (payment.hasFixedAmount) {
                    addAction(0, if (payment.isIncome) "Получено" else "Оплачено", action(context, payment, ACTION_PAY))
                } else {
                    // Nothing to book without the amount: the editor opens prefilled, the amount is typed in.
                    addAction(0, "Ввести сумму", enterAmount(context, payment))
                }
            }
            .addAction(0, "Пропустить", action(context, payment, ACTION_SKIP))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

    private fun dueText(payment: RecurringPaymentEntity): String {
        val today = LocalDate.now()
        val what = if (payment.isIncome) "Регулярный доход" else "Регулярный платёж"
        return if (payment.nextDue == today) "$what сегодня" else "$what, ждёт с ${formatDueDate(payment.nextDue, today)}"
    }

    private fun enterAmount(context: Context, payment: RecurringPaymentEntity): PendingIntent =
        PendingIntent.getActivity(
            context,
            payment.id.hashCode(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_RECURRING_ID, payment.id)
                .putExtra(MainActivity.EXTRA_RECURRING_INDEX, payment.nextIndex),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun action(context: Context, payment: RecurringPaymentEntity, action: String): PendingIntent {
        val intent = Intent(context, RecurringActionReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_ID, payment.id)
            .putExtra(EXTRA_INDEX, payment.nextIndex)
        // Distinct request codes per payment and action, or the PendingIntents would overwrite each other.
        val requestCode = (payment.id + action).hashCode()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    internal const val ACTION_PAY = "dev.depish.money_time.recurring.PAY"
    internal const val ACTION_SKIP = "dev.depish.money_time.recurring.SKIP"
    internal const val EXTRA_ID = "id"
    internal const val EXTRA_INDEX = "index"
}

private val RecurringPaymentEntity.isIncome get() = type == TransactionType.INCOME.storageValue

/** The morning check; plans the next one before it ends. */
class RecurringCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        RecurringReminders.notifyDue(applicationContext)
        RecurringReminders.scheduleNext(applicationContext)
        return Result.success()
    }
}

/** "Оплачено" / "Пропустить" tapped in the notification, on the phone or on the watch. */
class RecurringActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(RecurringReminders.EXTRA_ID) ?: return
        val index = intent.getIntExtra(RecurringReminders.EXTRA_INDEX, -1).takeIf { it >= 0 } ?: return
        val pay = intent.action == RecurringReminders.ACTION_PAY
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = MoneyTimeGraph.repository(context)
                val amount = if (pay) repository.findRecurring(id)?.amountMinor else null
                // An old notification of a payment whose amount was cleared since: nothing to book, keep it waiting.
                if (pay && (amount == null || amount <= 0L)) return@launch
                repository.settleRecurring(id, index, amount)
                RecurringReminders.dismiss(context, id)
                // Catching up on missed months: the next one is announced right away.
                RecurringReminders.notifyDue(context)
            } finally {
                pending.finish()
            }
        }
    }
}
