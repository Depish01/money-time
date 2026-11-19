package dev.depish.money_time.backup

import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity

internal fun category(
    id: String,
    name: String = id,
    type: String = "expense",
    updatedAt: Long = 1_000,
    deleted: Boolean = false,
) = CategoryEntity(
    id = id,
    name = name,
    icon = "ShoppingCart",
    type = type,
    sortOrder = 0,
    updatedAt = updatedAt,
    deleted = deleted,
    synced = false,
)

internal fun transaction(
    id: String,
    amountMinor: Long = 1_000,
    type: String = "expense",
    categoryId: String = "food",
    timestamp: Long = 1_700_000_000_000,
    note: String? = null,
    updatedAt: Long = 1_000,
    deleted: Boolean = false,
) = TransactionEntity(
    id = id,
    amountMinor = amountMinor,
    type = type,
    categoryId = categoryId,
    timestamp = timestamp,
    note = note,
    updatedAt = updatedAt,
    deleted = deleted,
    synced = false,
)
