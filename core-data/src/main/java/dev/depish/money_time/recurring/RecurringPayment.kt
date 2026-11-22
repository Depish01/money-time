package dev.depish.money_time.recurring

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** How often a [RecurringPaymentEntity] comes round. */
enum class RepeatUnit(val storageValue: String) {
    WEEK("week"),
    MONTH("month"),
    YEAR("year");

    companion object {
        fun fromStorage(value: String): RepeatUnit = entries.firstOrNull { it.storageValue == value } ?: MONTH
    }
}

/**
 * A payment that comes round on a schedule: rent, a subscription, the salary. It never books
 * anything by itself: on the day it is due the user confirms it ("paid", possibly with another
 * amount) or skips it, and only a confirmation creates an ordinary record.
 *
 * Phone only and not synced: the watch only ever sees the records made from it. Backed up with
 * the rest, merged by [updatedAt] like everything else.
 *
 * Occurrences are counted from [startEpochDay] rather than stepped from one to the next, so a
 * payment on the 31st falls on 28 February and is back on the 31st in March.
 */
@Entity(tableName = "recurring_payments")
data class RecurringPaymentEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    /**
     * The usual amount, in the account's currency; 0 when it differs every time (utility bills):
     * such a payment only reminds, and the amount is typed in when it is paid.
     */
    val amountMinor: Long,
    /** Expense or income, see [dev.depish.money_time.data.TransactionType]. */
    val type: String,
    val categoryId: String,
    val accountId: String,
    /** [RepeatUnit.storageValue]. */
    val repeat: String,
    /** The first occurrence, as [LocalDate.toEpochDay]. */
    val startEpochDay: Long,
    /** Occurrences before this one have been paid or skipped. */
    val nextIndex: Int = 0,
    /** The last occurrence the user was notified about, so each is announced once; -1 for none. */
    val notifiedIndex: Int = -1,
    val updatedAt: Long = System.currentTimeMillis(),
    /** Kept as a tombstone, so restoring an older backup does not bring a deleted payment back. */
    val deleted: Boolean = false,
) {
    val repeatUnit: RepeatUnit get() = RepeatUnit.fromStorage(repeat)

    /** False for a payment whose amount is entered each time, see [amountMinor]. */
    val hasFixedAmount: Boolean get() = amountMinor > 0

    val startDate: LocalDate get() = LocalDate.ofEpochDay(startEpochDay)

    /** The date of occurrence [index], 0 being [startDate]. */
    fun occurrence(index: Int): LocalDate = when (repeatUnit) {
        RepeatUnit.WEEK -> startDate.plusWeeks(index.toLong())
        // plusMonths/plusYears clamp to the month's last day: 31 January + 1 month is 28 February.
        RepeatUnit.MONTH -> startDate.plusMonths(index.toLong())
        RepeatUnit.YEAR -> startDate.plusYears(index.toLong())
    }

    /** The next occurrence still waiting to be paid or skipped. */
    val nextDue: LocalDate get() = occurrence(nextIndex)

    fun isDue(today: LocalDate): Boolean = !nextDue.isAfter(today)

    /**
     * After an edit that sets the next payment to [nextDate]: the schedule restarts there.
     * Unchanged date, unchanged state, so an already announced payment is not announced again.
     */
    fun rescheduled(nextDate: LocalDate): RecurringPaymentEntity =
        if (nextDate == nextDue) {
            this
        } else {
            copy(startEpochDay = nextDate.toEpochDay(), nextIndex = 0, notifiedIndex = -1)
        }
}

@Dao
interface RecurringPaymentDao {
    @Query("SELECT * FROM recurring_payments WHERE deleted = 0")
    fun observeAll(): Flow<List<RecurringPaymentEntity>>

    /** Tombstones included, for the backup. */
    @Query("SELECT * FROM recurring_payments")
    suspend fun all(): List<RecurringPaymentEntity>

    @Query("SELECT * FROM recurring_payments WHERE id = :id AND deleted = 0")
    suspend fun findById(id: String): RecurringPaymentEntity?

    @Upsert
    suspend fun upsert(payments: List<RecurringPaymentEntity>)

    @Query("UPDATE recurring_payments SET deleted = 1, updatedAt = :now WHERE id = :id")
    suspend fun delete(id: String, now: Long)

    /**
     * Moves past occurrence [index], only if it is still the one waiting: the notification and the
     * journal can both confirm the same payment, and only the first may book it. Returns the rows
     * changed, 0 when someone was faster.
     */
    @Query(
        "UPDATE recurring_payments SET nextIndex = :index + 1, updatedAt = :now " +
            "WHERE id = :id AND nextIndex = :index AND deleted = 0",
    )
    suspend fun advance(id: String, index: Int, now: Long): Int

    @Query("UPDATE recurring_payments SET notifiedIndex = :index WHERE id = :id AND notifiedIndex < :index")
    suspend fun markNotified(id: String, index: Int)
}
