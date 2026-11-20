package dev.depish.money_time.rates

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * The official rate of one currency against [dev.depish.money_time.format.Currencies.BASE].
 *
 * Quoted the way the National Bank publishes it: [rate] BYN for [scale] units, because some
 * currencies only make sense per 100 or 1000 (100 RUB, 1000 KZT). [rate] is a decimal string, not
 * a Double, so a quote like 3.2405 is kept exactly.
 *
 * Rates are a cache, not user data: they are never backed up, and the phone simply fetches them
 * again. The watch never goes online and receives them from the phone.
 */
@Entity(tableName = "exchange_rates")
data class ExchangeRateEntity(
    @PrimaryKey val currency: String,
    val scale: Int,
    val rate: String,
    /** The day the bank set this rate for, "2026-11-20". */
    val date: String,
    /** When this device fetched it; decides whether it is time to fetch again. */
    val fetchedAt: Long,
)

@Dao
interface ExchangeRateDao {
    @Query("SELECT * FROM exchange_rates")
    fun observeAll(): Flow<List<ExchangeRateEntity>>

    @Query("SELECT * FROM exchange_rates")
    suspend fun all(): List<ExchangeRateEntity>

    @Upsert
    suspend fun upsert(rates: List<ExchangeRateEntity>)
}
