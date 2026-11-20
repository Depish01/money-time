package dev.depish.money_time.backup

import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.DefaultAccounts
import dev.depish.money_time.data.TransactionEntity

internal fun account(
    id: String,
    name: String = id,
    currency: String = "BYN",
    openingBalanceMinor: Long = 0,
    updatedAt: Long = 1_000,
    deleted: Boolean = false,
) = AccountEntity(
    id = id,
    name = name,
    icon = "CreditCard",
    currency = currency,
    openingBalanceMinor = openingBalanceMinor,
    sortOrder = 0,
    updatedAt = updatedAt,
    deleted = deleted,
    synced = false,
)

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
    categoryId: String? = "food",
    accountId: String = DefaultAccounts.DEFAULT_ACCOUNT_ID,
    timestamp: Long = 1_700_000_000_000,
    note: String? = null,
    updatedAt: Long = 1_000,
    deleted: Boolean = false,
) = TransactionEntity(
    id = id,
    amountMinor = amountMinor,
    type = type,
    categoryId = categoryId,
    accountId = accountId,
    timestamp = timestamp,
    note = note,
    updatedAt = updatedAt,
    deleted = deleted,
    synced = false,
)

internal fun transfer(
    id: String,
    from: String,
    amountMinor: Long,
    to: String,
    toAmountMinor: Long,
    timestamp: Long = 1_700_000_000_000,
    updatedAt: Long = 1_000,
) = TransactionEntity(
    id = id,
    amountMinor = amountMinor,
    type = "transfer",
    categoryId = null,
    accountId = from,
    toAccountId = to,
    toAmountMinor = toAmountMinor,
    timestamp = timestamp,
    updatedAt = updatedAt,
    deleted = false,
    synced = false,
)
