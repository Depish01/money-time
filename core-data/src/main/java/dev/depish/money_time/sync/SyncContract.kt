package dev.depish.money_time.sync

import com.google.android.gms.wearable.DataMap
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.DefaultAccounts
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.rates.ExchangeRateEntity
import dev.depish.money_time.format.KOPECKS_PER_RUBLE

/**
 * The wire format shared by the watch and the phone.
 *
 * Two kinds of payload travel over the Data Layer, and they are deliberately treated differently:
 *
 *  - **Transactions are events.** Each pending row is published as its own DataItem under
 *    [TRANSACTION_PREFIX], the receiver acknowledges it on [ACK_TRANSACTIONS], and the sender then
 *    drops the DataItem. Without that the outbox would grow forever.
 *  - **Categories are state.** The master republishes its whole set every sync and never deletes
 *    the DataItems, so a watch that connects later still converges. The Data Layer de-duplicates
 *    identical content, so republishing unchanged categories costs nothing and fires no events.
 */
internal object SyncPaths {
    const val TRANSACTION_PREFIX = "/tx/"
    const val CATEGORY_PREFIX = "/cat/"
    /** Accounts are state like categories: published by the phone, never deleted. */
    const val ACCOUNT_PREFIX = "/acc/"
    /** The phone's cached exchange rates, as one item: the watch never goes online itself. */
    const val RATES = "/rates"
    /** Settings the phone makes for the watch, such as the account its expenses go to. */
    const val WATCH_SETTINGS = "/watch"
    const val ACK_TRANSACTIONS = "/ack/tx"
}

private object Keys {
    const val ID = "id"
    /** Kopecks as a Long; the authoritative amount since schema v3. */
    const val AMOUNT_MINOR = "amountMinor"
    /** Legacy rubles as a Double. Still written so a not-yet-updated device can read the row. */
    const val AMOUNT = "amount"
    const val TYPE = "type"
    const val CATEGORY_ID = "categoryId"
    const val ACCOUNT_ID = "accountId"
    const val TO_ACCOUNT_ID = "toAccountId"
    const val TO_AMOUNT_MINOR = "toAmountMinor"
    const val CURRENCY = "currency"
    const val OPENING_BALANCE_MINOR = "openingBalanceMinor"
    const val RATES = "rates"
    const val SCALE = "scale"
    const val RATE = "rate"
    const val DATE = "date"
    const val FETCHED_AT = "fetchedAt"
    const val WATCH_ACCOUNT_ID = "watchAccountId"
    const val TIMESTAMP = "timestamp"
    const val NOTE = "note"
    const val UPDATED_AT = "updatedAt"
    const val DELETED = "deleted"
    const val NAME = "name"
    const val ICON = "icon"
    const val SORT_ORDER = "sortOrder"
}

/**
 * `synced` is never transmitted: it describes this device's outbox, not the record.
 *
 * The amount travels twice. The phone and the watch are updated separately, so for a while one of
 * them may still run a build that only knows the Double field; writing both keeps either side able
 * to read what the other sends. The Double can be dropped once both apps are past v3.
 *
 * A transfer carries no category. A pre-v4 reader requires one and drops the item, which is the
 * lesser evil: it would otherwise show the transfer as income. Both apps should be updated together.
 */
internal fun TransactionEntity.toDataMap(): DataMap = DataMap().apply {
    putString(Keys.ID, id)
    putLong(Keys.AMOUNT_MINOR, amountMinor)
    putDouble(Keys.AMOUNT, amountMinor / KOPECKS_PER_RUBLE.toDouble())
    putString(Keys.TYPE, type)
    categoryId?.let { putString(Keys.CATEGORY_ID, it) }
    putString(Keys.ACCOUNT_ID, accountId)
    toAccountId?.let { putString(Keys.TO_ACCOUNT_ID, it) }
    toAmountMinor?.let { putLong(Keys.TO_AMOUNT_MINOR, it) }
    putLong(Keys.TIMESTAMP, timestamp)
    note?.let { putString(Keys.NOTE, it) }
    putLong(Keys.UPDATED_AT, updatedAt)
    putBoolean(Keys.DELETED, deleted)
}

internal fun DataMap.toTransaction(): TransactionEntity? {
    val id = getString(Keys.ID) ?: return null
    val type = getString(Keys.TYPE) ?: return null
    val isTransfer = type == TransactionType.TRANSFER.storageValue
    val categoryId = getString(Keys.CATEGORY_ID)
    val toAccountId = getString(Keys.TO_ACCOUNT_ID)
    val toAmountMinor = if (containsKey(Keys.TO_AMOUNT_MINOR)) getLong(Keys.TO_AMOUNT_MINOR) else null
    // An incomplete row would break every balance it touches; better to not apply it at all.
    if (isTransfer && (toAccountId == null || toAmountMinor == null)) return null
    if (!isTransfer && categoryId == null) return null
    return TransactionEntity(
        id = id,
        amountMinor = if (containsKey(Keys.AMOUNT_MINOR)) {
            getLong(Keys.AMOUNT_MINOR)
        } else {
            // Sent by a pre-v3 build: rubles as a Double, rounded the same way the migration does.
            Math.round(getDouble(Keys.AMOUNT) * KOPECKS_PER_RUBLE)
        },
        type = type,
        categoryId = categoryId,
        // Sent by a pre-v4 build, which had a single implicit account: the one v4 migrates it to.
        accountId = getString(Keys.ACCOUNT_ID) ?: DefaultAccounts.DEFAULT_ACCOUNT_ID,
        toAccountId = toAccountId,
        toAmountMinor = toAmountMinor,
        timestamp = getLong(Keys.TIMESTAMP),
        note = getString(Keys.NOTE),
        updatedAt = getLong(Keys.UPDATED_AT),
        deleted = getBoolean(Keys.DELETED),
        // It arrived from the other device, so there is nothing to push back.
        synced = true,
    )
}

internal fun CategoryEntity.toDataMap(): DataMap = DataMap().apply {
    putString(Keys.ID, id)
    putString(Keys.NAME, name)
    putString(Keys.ICON, icon)
    putString(Keys.TYPE, type)
    putInt(Keys.SORT_ORDER, sortOrder)
    putLong(Keys.UPDATED_AT, updatedAt)
    putBoolean(Keys.DELETED, deleted)
}

internal fun DataMap.toCategory(): CategoryEntity? {
    val id = getString(Keys.ID) ?: return null
    return CategoryEntity(
        id = id,
        name = getString(Keys.NAME) ?: return null,
        icon = getString(Keys.ICON) ?: return null,
        type = getString(Keys.TYPE) ?: return null,
        sortOrder = getInt(Keys.SORT_ORDER),
        updatedAt = getLong(Keys.UPDATED_AT),
        deleted = getBoolean(Keys.DELETED),
        synced = true,
    )
}

internal fun AccountEntity.toDataMap(): DataMap = DataMap().apply {
    putString(Keys.ID, id)
    putString(Keys.NAME, name)
    putString(Keys.ICON, icon)
    putString(Keys.CURRENCY, currency)
    putLong(Keys.OPENING_BALANCE_MINOR, openingBalanceMinor)
    putInt(Keys.SORT_ORDER, sortOrder)
    putLong(Keys.UPDATED_AT, updatedAt)
    putBoolean(Keys.DELETED, deleted)
}

internal fun DataMap.toAccount(): AccountEntity? {
    val id = getString(Keys.ID) ?: return null
    return AccountEntity(
        id = id,
        name = getString(Keys.NAME) ?: return null,
        icon = getString(Keys.ICON) ?: return null,
        currency = getString(Keys.CURRENCY) ?: return null,
        openingBalanceMinor = getLong(Keys.OPENING_BALANCE_MINOR),
        sortOrder = getInt(Keys.SORT_ORDER),
        updatedAt = getLong(Keys.UPDATED_AT),
        deleted = getBoolean(Keys.DELETED),
        synced = true,
    )
}

internal fun List<ExchangeRateEntity>.toRatesDataMap(): DataMap = DataMap().apply {
    putDataMapArrayList(
        Keys.RATES,
        ArrayList(
            map { rate ->
                DataMap().apply {
                    putString(Keys.CURRENCY, rate.currency)
                    putInt(Keys.SCALE, rate.scale)
                    putString(Keys.RATE, rate.rate)
                    putString(Keys.DATE, rate.date)
                    putLong(Keys.FETCHED_AT, rate.fetchedAt)
                }
            },
        ),
    )
}

internal fun DataMap.toRates(): List<ExchangeRateEntity> =
    getDataMapArrayList(Keys.RATES).orEmpty().mapNotNull { item ->
        ExchangeRateEntity(
            currency = item.getString(Keys.CURRENCY) ?: return@mapNotNull null,
            scale = item.getInt(Keys.SCALE),
            rate = item.getString(Keys.RATE) ?: return@mapNotNull null,
            date = item.getString(Keys.DATE).orEmpty(),
            fetchedAt = item.getLong(Keys.FETCHED_AT),
        )
    }

internal fun watchSettingsDataMap(watchAccountId: String?): DataMap = DataMap().apply {
    watchAccountId?.let { putString(Keys.WATCH_ACCOUNT_ID, it) }
}

/** Null when the phone has not chosen an account for the watch. */
internal fun DataMap.toWatchAccountId(): String? = getString(Keys.WATCH_ACCOUNT_ID)
