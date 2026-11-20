package dev.depish.money_time.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * A transaction is created independently on the watch and on the phone, so the primary key is a
 * UUID rather than an auto-increment: ids never collide between devices.
 *
 * [updatedAt] and [deleted] exist for the Data Layer sync. Rows are never removed physically —
 * a hard delete cannot be replicated, the record would simply come back from the other device on
 * the next sync. Instead the row is tombstoned and the tombstone travels like any other change.
 *
 * The columns added in schema v2 carry an explicit `defaultValue`, because the migration adds them
 * with a SQL default and Room compares those defaults when it validates the schema. [synced]
 * predates v2 and has no SQL default, so it must stay un-annotated.
 */
@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    /**
     * Whole kopecks, always positive; [type] says which way the money moved. Stored as an integer
     * since schema v3 — floating-point rubles accumulated rounding errors in every sum.
     */
    val amountMinor: Long,
    val type: String,
    /** Null only for a [TransactionType.TRANSFER]: moving money between own accounts has no category. */
    val categoryId: String?,
    /**
     * The account the money left (expense, transfer) or arrived at (income); [amountMinor] is in
     * its currency. Since schema v4.
     */
    val accountId: String,
    /** Transfers only: where the money went. */
    val toAccountId: String? = null,
    /**
     * Transfers only: what arrived, in [toAccountId]'s currency. Entered by hand rather than
     * derived from an exchange rate — the bank's rate and fee are only known from the statement.
     */
    val toAmountMinor: Long? = null,
    val timestamp: Long,
    val note: String? = null,
    /** Wall-clock time of the last local edit. Conflicts between devices are resolved on it. */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = System.currentTimeMillis(),
    /** Tombstone flag; rows with it set are hidden from every query but still synced. */
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
    /** False while the row still has to be pushed to the other device. */
    val synced: Boolean = false,
)
