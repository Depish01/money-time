package dev.depish.money_time.data

enum class TransactionType(val storageValue: String) {
    EXPENSE("expense"),
    INCOME("income"),
}
