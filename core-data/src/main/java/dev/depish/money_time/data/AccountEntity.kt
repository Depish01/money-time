package dev.depish.money_time.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A card, cash, an e-wallet. Every transaction belongs to one; a transfer also names a second.
 *
 * The balance is deliberately not stored. It is [openingBalanceMinor] plus everything booked on
 * the account, computed on read (see [AccountDao.observeBalances]). A stored total would drift
 * from the records sooner or later — on a sync, a restore, an edit of an old entry — while a
 * computed one is right by construction.
 *
 * Accounts are synced like categories: edited on the phone only, flowing out to the watch.
 * [deleted] means archived: past transactions still point here and need the name and currency.
 */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val icon: String,
    /** ISO 4217 code. Every amount booked on this account is in this currency. */
    val currency: String,
    /** What the account held before the first record in the app, in its own currency's minor units. */
    val openingBalanceMinor: Long,
    val sortOrder: Int,
    val updatedAt: Long,
    val deleted: Boolean,
    val synced: Boolean,
)

/** One row of [AccountDao.observeBalances]; [balanceMinor] is in the account's own currency. */
data class AccountBalance(
    val accountId: String,
    val balanceMinor: Long,
)
