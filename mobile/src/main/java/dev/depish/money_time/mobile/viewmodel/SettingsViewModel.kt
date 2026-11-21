package dev.depish.money_time.mobile.viewmodel

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.depish.money_time.backup.BackupContents
import dev.depish.money_time.backup.BackupFormat
import dev.depish.money_time.backup.BackupFormatException
import dev.depish.money_time.backup.CsvExport
import dev.depish.money_time.backup.RestorePlan
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.DevicePreferences
import dev.depish.money_time.data.FinanceRepository
import dev.depish.money_time.data.watchAccount
import dev.depish.money_time.format.Currencies
import dev.depish.money_time.rates.ExchangeRateEntity
import dev.depish.money_time.rates.ExchangeRateUpdater
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A backup that has been read and checked, waiting for the user to confirm the restore. */
class PendingRestore(val contents: BackupContents, val plan: RestorePlan) {
    val liveTransactionCount: Int = contents.transactions.count { !it.deleted }
}

/**
 * The settings screen: exchange rates, and export, backup and restore. Files are reached through
 * the Storage Access Framework, so the user picks where they go — Downloads, Drive, a messenger —
 * and the app needs no storage permission.
 *
 * Kept apart from [MobileFinanceViewModel]: none of this is about the journal, and the
 * [ContentResolver] is passed per call rather than held, so no Context outlives a screen.
 */
class SettingsViewModel(
    private val repository: FinanceRepository,
    private val rateUpdater: ExchangeRateUpdater,
    private val preferences: DevicePreferences,
    private val requestSync: () -> Unit,
) : ViewModel() {

    /** Accounts the watch can book on, and the one it books on now. */
    val accounts: StateFlow<List<AccountEntity>> =
        repository.accounts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val watchAccount: StateFlow<AccountEntity?> =
        repository.watchAccount(preferences).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Stored on the phone and pushed to the watch, which keeps its own copy for when it is offline. */
    fun setWatchAccount(accountId: String) {
        if (preferences.setWatchAccountId(accountId)) requestSync()
    }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** The cached official rates, most important currencies first. */
    val rates: StateFlow<List<ExchangeRateEntity>> = repository.exchangeRates
        .map { rates -> rates.sortedBy { rate -> Currencies.supported.indexOfFirst { it.code == rate.currency } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _refreshingRates = MutableStateFlow(false)
    val refreshingRates: StateFlow<Boolean> = _refreshingRates.asStateFlow()

    fun refreshRates() {
        if (_refreshingRates.value) return
        _refreshingRates.value = true
        viewModelScope.launch {
            val message = when (val result = rateUpdater.refresh()) {
                is ExchangeRateUpdater.Result.Updated -> "Курсы обновлены"
                is ExchangeRateUpdater.Result.Failed -> "Не удалось обновить курсы. Проверьте интернет"
                ExchangeRateUpdater.Result.StillFresh -> null
            }
            _refreshingRates.value = false
            message?.let { _messages.send(it) }
        }
    }

    private val _pendingRestore = MutableStateFlow<PendingRestore?>(null)
    val pendingRestore: StateFlow<PendingRestore?> = _pendingRestore.asStateFlow()

    /** One-off results for a snackbar. A channel, so a message is shown once and not again after rotation. */
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    fun exportCsv(resolver: ContentResolver, uri: Uri) = runFileJob("Не удалось сохранить файл") {
        val snapshot = repository.backupSnapshot()
        val csv = CsvExport.build(snapshot.transactions, snapshot.categories, snapshot.accounts)
        resolver.writeText(uri, csv)
        "Экспортировано записей: ${snapshot.transactions.count { !it.deleted }}"
    }

    fun saveBackup(resolver: ContentResolver, uri: Uri) = runFileJob("Не удалось сохранить копию") {
        val snapshot = repository.backupSnapshot()
        resolver.writeText(uri, BackupFormat.encode(snapshot))
        "Копия сохранена, записей: ${snapshot.transactions.count { !it.deleted }}"
    }

    /** Reads and checks the file; the restore itself waits for [confirmRestore]. */
    fun readBackup(resolver: ContentResolver, uri: Uri) = runFileJob("Не удалось прочитать файл") {
        val contents = BackupFormat.decode(resolver.readText(uri))
        val plan = repository.planRestore(contents)
        if (plan.isEmpty) {
            "Всё из этой копии уже есть на телефоне"
        } else {
            _pendingRestore.value = PendingRestore(contents, plan)
            null
        }
    }

    fun confirmRestore() {
        val pending = _pendingRestore.value ?: return
        _pendingRestore.value = null
        runFileJob("Не удалось восстановить копию") {
            val applied = repository.applyRestore(pending.contents)
            if (applied.isEmpty) {
                "Всё из этой копии уже есть на телефоне"
            } else {
                "Восстановлено: добавлено ${applied.transactionsAdded}, обновлено ${applied.transactionsUpdated}"
            }
        }
    }

    fun dismissRestore() {
        _pendingRestore.value = null
    }

    /** Runs [job] off the main thread; its non-null result, or an error, becomes a snackbar message. */
    private fun runFileJob(failureMessage: String, job: suspend () -> String?) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) { job() }
            } catch (e: BackupFormatException) {
                e.message
            } catch (e: IOException) {
                failureMessage
            } catch (e: SecurityException) {
                // The provider revoked access to the file, e.g. a cloud file that went offline.
                failureMessage
            } finally {
                _busy.value = false
            }
            message?.let { _messages.send(it) }
        }
    }
}

/** "wt", not the default "w": overwriting a longer existing file must not leave its tail behind. */
private fun ContentResolver.writeText(uri: Uri, text: String) {
    val stream = openOutputStream(uri, "wt") ?: throw IOException("No output stream for $uri")
    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
}

private fun ContentResolver.readText(uri: Uri): String {
    val stream = openInputStream(uri) ?: throw IOException("No input stream for $uri")
    return stream.use { it.readBytes().toString(Charsets.UTF_8) }
}

class SettingsViewModelFactory(
    private val repository: FinanceRepository,
    private val rateUpdater: ExchangeRateUpdater,
    private val preferences: DevicePreferences,
    private val requestSync: () -> Unit,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        SettingsViewModel(repository, rateUpdater, preferences, requestSync) as T
}
