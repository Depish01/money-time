package dev.depish.money_time.mobile.bank

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.depish.money_time.bank.BankDraftEntity
import dev.depish.money_time.data.MoneyTimeGraph
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.format.formatAmount
import dev.depish.money_time.mobile.MainActivity
import dev.depish.money_time.mobile.R
import dev.depish.money_time.mobile.recurring.RecurringReminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Reads every notification the system shows, keeps the ones with an amount in them and turns
 * those matching a rule into drafts. Runs only once the user grants notification access.
 */
class BankNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * What Android 15 puts in place of a notification it thinks holds a one-time code, in the
     * device language: "Конфиденциальная информация в уведомлении скрыта". The real text never
     * reaches the app, but this way the settings can say so instead of staying silent.
     */
    private val redactedMessage: String? by lazy {
        val resources = android.content.res.Resources.getSystem()
        val id = resources.getIdentifier("redacted_notification_message", "string", "android")
        if (id == 0) null else resources.getString(id)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Our own reminders and drafts carry amounts too.
        if (sbn.packageName == packageName) return
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val appLabel = appLabel(sbn.packageName)
        if (body == redactedMessage) {
            scope.launch {
                MoneyTimeGraph.bankRepository(this@BankNotificationListener)
                    .onHidden(sbn.packageName, appLabel, sbn.postTime)
            }
            return
        }
        scope.launch {
            val draft = MoneyTimeGraph.bankRepository(this@BankNotificationListener)
                .onNotification(sbn.packageName, appLabel, title, body, sbn.postTime)
            if (draft != null) DraftNotifier.show(this@BankNotificationListener, draft)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun appLabel(packageName: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }

    companion object {
        fun isEnabled(context: Context): Boolean =
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
    }
}

/**
 * "−7,90 руб. · MAGAZIN GROSHYK" with the likeliest categories as buttons: one tap books it, on the
 * phone or on the watch, which mirrors the notification. Tapping the notification itself opens the
 * editor with everything filled in.
 */
object DraftNotifier {

    private const val CHANNEL_ID = "bank_drafts"
    private const val TAG_PREFIX = "draft:"
    private const val NOTIFICATION_ID = 2

    suspend fun show(context: Context, draft: BankDraftEntity) {
        if (!RecurringReminders.canNotify(context)) return
        val bank = MoneyTimeGraph.bankRepository(context)
        val finance = MoneyTimeGraph.repository(context)
        val accountId = bank.accountIdFor(draft)
        val account = accountId?.let { id -> finance.allAccounts().firstOrNull { it.id == id } }
        val currency = draft.currency ?: account?.currency ?: Currencies.BASE
        val direct = bank.canBookDirectly(draft)
        val categories = if (direct) {
            val byId = finance.categoriesByType(draft.type).first().associateBy { it.id }
            bank.suggestedCategoryIds(draft, limit = 2).mapNotNull(byId::get)
        } else {
            emptyList()
        }

        val income = draft.type == TransactionType.INCOME.storageValue
        val title = (if (income) "+" else "−") + formatAmount(draft.amountMinor, currency) +
            (draft.merchant?.let { " · $it" } ?: "")
        val text = when {
            draft.duplicateOfId != null -> "Похоже, уже записано. Если нет — выберите категорию"
            account == null -> "Нажмите, чтобы выбрать счёт" + (draft.cardKey?.let { " для карты $it" } ?: "")
            !direct -> "Нажмите, чтобы записать: валюта счёта «${account.name}» другая"
            else -> "${account.name} · выберите категорию"
        }

        ensureChannel(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setWhen(draft.postedAt)
            .setShowWhen(true)
            .setContentIntent(openEditor(context, draft))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
        categories.forEach { category ->
            builder.addAction(0, category.name, action(context, draft, ACTION_BOOK, category.id))
        }
        builder.addAction(0, "Отклонить", action(context, draft, ACTION_DISMISS, null))
        context.getSystemService(NotificationManager::class.java).notify(TAG_PREFIX + draft.id, NOTIFICATION_ID, builder.build())
    }

    /** Takes down notifications of drafts that are no longer pending, settled in the app or elsewhere. */
    fun dismissSettled(context: Context, pendingIds: Set<String>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications
            .filter { it.tag?.startsWith(TAG_PREFIX) == true && it.tag.removePrefix(TAG_PREFIX) !in pendingIds }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    fun dismiss(context: Context, draftId: String) {
        context.getSystemService(NotificationManager::class.java).cancel(TAG_PREFIX + draftId, NOTIFICATION_ID)
    }

    private fun ensureChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Покупки из уведомлений банка", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Черновик записи после оплаты картой: выбрать категорию или отклонить" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun openEditor(context: Context, draft: BankDraftEntity): PendingIntent =
        PendingIntent.getActivity(
            context,
            draft.id.hashCode(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_DRAFT_ID, draft.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun action(context: Context, draft: BankDraftEntity, action: String, categoryId: String?): PendingIntent {
        val intent = Intent(context, DraftActionReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_DRAFT, draft.id)
            .putExtra(EXTRA_CATEGORY, categoryId)
        return PendingIntent.getBroadcast(
            context,
            (draft.id + action + categoryId).hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    internal const val ACTION_BOOK = "dev.depish.money_time.bank.BOOK"
    internal const val ACTION_DISMISS = "dev.depish.money_time.bank.DISMISS"
    internal const val EXTRA_DRAFT = "draft"
    internal const val EXTRA_CATEGORY = "category"
}

/** A category or "Отклонить" tapped in a draft's notification. */
class DraftActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val draftId = intent.getStringExtra(DraftNotifier.EXTRA_DRAFT) ?: return
        val categoryId = intent.getStringExtra(DraftNotifier.EXTRA_CATEGORY)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val bank = MoneyTimeGraph.bankRepository(context)
                when (intent.action) {
                    DraftNotifier.ACTION_BOOK -> if (categoryId != null) bank.book(draftId, categoryId)
                    DraftNotifier.ACTION_DISMISS -> bank.dismiss(draftId)
                }
                DraftNotifier.dismiss(context, draftId)
            } finally {
                pending.finish()
            }
        }
    }
}
