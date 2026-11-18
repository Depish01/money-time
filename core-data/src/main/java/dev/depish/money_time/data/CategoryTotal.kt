package dev.depish.money_time.data

/** Result of the per-category aggregation behind the monthly statistics. [total] is in kopecks. */
data class CategoryTotal(
    val categoryId: String,
    val total: Long,
    val count: Int,
)
