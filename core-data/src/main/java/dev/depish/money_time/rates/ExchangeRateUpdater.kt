package dev.depish.money_time.rates

import dev.depish.money_time.data.FinanceRepository
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the cached rates fresh. Phone only: the watch gets the rates from the phone.
 *
 * There is no background job. The bank sets rates once a day, so checking when the app starts —
 * plus a manual refresh in the settings — is enough, and costs no extra library or permission.
 */
class ExchangeRateUpdater(private val repository: FinanceRepository) {

    sealed interface Result {
        data class Updated(val count: Int) : Result
        data object StillFresh : Result
        data class Failed(val error: IOException) : Result
    }

    private val lock = Mutex()

    /** Fetches only when the newest cached rate is older than [maxAgeMillis] or there is none. */
    suspend fun refreshIfStale(maxAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS): Result = lock.withLock {
        val newest = repository.allRates().maxOfOrNull { it.fetchedAt }
        if (newest != null && System.currentTimeMillis() - newest < maxAgeMillis) Result.StillFresh else fetch()
    }

    /** Always fetches; the user asked for it. A second call while one is running waits for it. */
    suspend fun refresh(): Result = lock.withLock { fetch() }

    private suspend fun fetch(): Result = try {
        val rates = withContext(Dispatchers.IO) { NbrbRates.fetch() }
        repository.saveRates(rates)
        Result.Updated(rates.size)
    } catch (e: IOException) {
        // Offline or the bank is down: the cached rates stay in use.
        Result.Failed(e)
    }

    companion object {
        const val DEFAULT_MAX_AGE_MILLIS = 6 * 60 * 60 * 1000L
    }
}
