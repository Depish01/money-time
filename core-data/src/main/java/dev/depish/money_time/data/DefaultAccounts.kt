package dev.depish.money_time.data

/**
 * The account every pre-accounts record is moved to, and the one a fresh install starts with.
 *
 * Its id is fixed rather than random: the phone and the watch create it independently — in the
 * v4 migration or on a fresh install — and must end up with the same row, or the sync would see
 * two different accounts.
 */
object DefaultAccounts {
    const val DEFAULT_ACCOUNT_ID = "acc_default"
    const val BASE_CURRENCY = dev.depish.money_time.format.Currencies.BASE

    fun list(): List<AccountEntity> = listOf(
        AccountEntity(
            id = DEFAULT_ACCOUNT_ID,
            name = "Основной",
            icon = "AccountBalanceWallet",
            currency = BASE_CURRENCY,
            openingBalanceMinor = 0,
            sortOrder = 0,
            // "Never edited", like the seed categories, so any real edit synced or restored wins.
            updatedAt = 0,
            deleted = false,
            // Identical on both devices; nothing to push until it is edited.
            synced = true,
        ),
    )
}
