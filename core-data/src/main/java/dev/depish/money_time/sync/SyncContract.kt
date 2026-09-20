package dev.depish.money_time.sync

import com.google.android.gms.wearable.DataMap
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity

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
    const val ACK_TRANSACTIONS = "/ack/tx"
}

private object Keys {
    const val ID = "id"
    const val AMOUNT = "amount"
    const val TYPE = "type"
    const val CATEGORY_ID = "categoryId"
    const val TIMESTAMP = "timestamp"
    const val NOTE = "note"
    const val UPDATED_AT = "updatedAt"
    const val DELETED = "deleted"
    const val NAME = "name"
    const val ICON = "icon"
    const val SORT_ORDER = "sortOrder"
}

/** `synced` is never transmitted: it describes this device's outbox, not the record. */
internal fun TransactionEntity.toDataMap(): DataMap = DataMap().apply {
    putString(Keys.ID, id)
    putDouble(Keys.AMOUNT, amount)
    putString(Keys.TYPE, type)
    putString(Keys.CATEGORY_ID, categoryId)
    putLong(Keys.TIMESTAMP, timestamp)
    note?.let { putString(Keys.NOTE, it) }
    putLong(Keys.UPDATED_AT, updatedAt)
    putBoolean(Keys.DELETED, deleted)
}

internal fun DataMap.toTransaction(): TransactionEntity? {
    val id = getString(Keys.ID) ?: return null
    return TransactionEntity(
        id = id,
        amount = getDouble(Keys.AMOUNT),
        type = getString(Keys.TYPE) ?: return null,
        categoryId = getString(Keys.CATEGORY_ID) ?: return null,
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
