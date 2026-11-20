package dev.depish.money_time.data

/**
 * Result of the per-category aggregation behind the statistics: one row per category and
 * currency, since a category can be paid from accounts in different currencies. [total] is in
 * [currency]'s minor units.
 */
data class CategoryTotal(
    val categoryId: String,
    val currency: String,
    val total: Long,
    val count: Int,
)
