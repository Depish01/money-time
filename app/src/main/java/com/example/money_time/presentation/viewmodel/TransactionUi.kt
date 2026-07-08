package com.example.money_time.presentation.viewmodel

import com.example.money_time.data.CategoryEntity
import com.example.money_time.data.TransactionEntity

data class TransactionUi(
    val transaction: TransactionEntity,
    val category: CategoryEntity?,
)
