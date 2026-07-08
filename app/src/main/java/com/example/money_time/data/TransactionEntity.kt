package com.example.money_time.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val amount: Double,
    val type: String,
    val categoryId: String,
    val timestamp: Long,
    val note: String? = null,
    val synced: Boolean = false,
)
