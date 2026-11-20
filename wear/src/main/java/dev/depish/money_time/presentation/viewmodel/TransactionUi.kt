package dev.depish.money_time.presentation.viewmodel

import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity

data class TransactionUi(
    val transaction: TransactionEntity,
    val category: CategoryEntity?,
    /** The currency of the record's account; the amount is shown in it, never converted. */
    val currency: String,
)
