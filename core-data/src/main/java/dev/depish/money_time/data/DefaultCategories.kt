package dev.depish.money_time.data

/**
 * Seed categories. The list order is the dial order on the watch, and it is written into
 * [CategoryEntity.sortOrder] so both devices show the same order regardless of insertion order.
 */
object DefaultCategories {

    private data class Seed(val id: String, val name: String, val icon: String, val type: TransactionType)

    private val seeds = listOf(
        Seed("exp_groceries", "Продукты", "ShoppingCart", TransactionType.EXPENSE),
        Seed("exp_transport", "Транспорт", "DirectionsCar", TransactionType.EXPENSE),
        Seed("exp_cafe", "Кафе", "Restaurant", TransactionType.EXPENSE),
        Seed("exp_entertainment", "Развлечения", "Movie", TransactionType.EXPENSE),
        Seed("exp_health", "Здоровье", "LocalHospital", TransactionType.EXPENSE),
        Seed("exp_home", "Дом", "Home", TransactionType.EXPENSE),
        Seed("exp_clothes", "Одежда", "Checkroom", TransactionType.EXPENSE),
        Seed("exp_other", "Прочее", "MoreHoriz", TransactionType.EXPENSE),
        Seed("inc_salary", "Зарплата", "AttachMoney", TransactionType.INCOME),
        Seed("inc_side_job", "Подработка", "Work", TransactionType.INCOME),
        Seed("inc_other", "Прочее", "MoreHoriz", TransactionType.INCOME),
    )

    fun list(): List<CategoryEntity> = seeds.mapIndexed { index, seed ->
        CategoryEntity(
            id = seed.id,
            name = seed.name,
            icon = seed.icon,
            type = seed.type.storageValue,
            sortOrder = index,
            // "Never edited". Stamping the install time instead made a fresh seed look newer than
            // a rename made earlier on another install, so restoring a backup onto a new phone
            // would lose that rename to the untouched seed.
            updatedAt = 0,
            // Seeds are identical on both devices, so there is nothing to push for them.
            synced = true,
        )
    }
}
