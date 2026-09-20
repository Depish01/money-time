package dev.depish.money_time.presentation.viewmodel

import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity

data class TransactionUi(
    val transaction: TransactionEntity,
    val category: CategoryEntity?,
)
