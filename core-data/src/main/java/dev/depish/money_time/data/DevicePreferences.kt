package dev.depish.money_time.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine

/**
 * Small settings that are not records and need no history, so no database table: plain
 * [SharedPreferences]. Not part of the backup either — they are trivial to set again.
 *
 * The phone writes [watchAccountId]; the sync carries it to the watch, which stores it here too.
 */
class DevicePreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("money_time_preferences", Context.MODE_PRIVATE)

    /** The account expenses entered on the watch go to. Null until the user picks one. */
    val watchAccountId: Flow<String?> = observeString(KEY_WATCH_ACCOUNT)

    fun currentWatchAccountId(): String? = prefs.getString(KEY_WATCH_ACCOUNT, null)

    /** Returns whether anything changed, so the caller only pushes a real change to the watch. */
    fun setWatchAccountId(accountId: String?): Boolean {
        if (currentWatchAccountId() == accountId) return false
        prefs.edit().apply {
            if (accountId == null) remove(KEY_WATCH_ACCOUNT) else putString(KEY_WATCH_ACCOUNT, accountId)
        }.apply()
        return true
    }

    private fun observeString(key: String): Flow<String?> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key) trySend(prefs.getString(key, null))
        }
        trySend(prefs.getString(key, null))
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private companion object {
        const val KEY_WATCH_ACCOUNT = "watch_account_id"
    }
}

/**
 * The account the watch books on: the chosen one while it is active; otherwise the default account,
 * otherwise the first active one. An archived choice must not keep receiving expenses.
 */
fun resolveWatchAccount(chosenId: String?, activeAccounts: List<AccountEntity>): AccountEntity? =
    activeAccounts.firstOrNull { it.id == chosenId }
        ?: activeAccounts.firstOrNull { it.id == DefaultAccounts.DEFAULT_ACCOUNT_ID }
        ?: activeAccounts.firstOrNull()

/** [resolveWatchAccount] as a flow over the stored choice and the live account list. */
fun FinanceRepository.watchAccount(preferences: DevicePreferences): Flow<AccountEntity?> =
    combine(preferences.watchAccountId, accounts, ::resolveWatchAccount)
