package dev.depish.money_time.data

enum class TransactionType(val storageValue: String) {
    EXPENSE("expense"),
    INCOME("income"),

    /**
     * Money moved between two of the user's own accounts. Neither spent nor earned, so it never
     * counts towards expense or income totals; it only shifts balances.
     */
    TRANSFER("transfer"),
}
