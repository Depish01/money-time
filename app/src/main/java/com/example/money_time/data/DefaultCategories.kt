package com.example.money_time.data

object DefaultCategories {

    fun list(): List<CategoryEntity> = listOf(
        CategoryEntity(id = "exp_groceries", name = "Продукты", icon = "ShoppingCart", type = TransactionType.EXPENSE.storageValue),
        CategoryEntity(id = "exp_transport", name = "Транспорт", icon = "DirectionsCar", type = TransactionType.EXPENSE.storageValue),
        CategoryEntity(id = "exp_cafe", name = "Кафе", icon = "Restaurant", type = TransactionType.EXPENSE.storageValue),
        CategoryEntity(id = "exp_entertainment", name = "Развлечения", icon = "Movie", type = TransactionType.EXPENSE.storageValue),
        CategoryEntity(id = "exp_health", name = "Здоровье", icon = "LocalHospital", type = TransactionType.EXPENSE.storageValue),
        CategoryEntity(id = "exp_home", name = "Дом", icon = "Home", type = TransactionType.EXPENSE.storageValue),
        CategoryEntity(id = "exp_clothes", name = "Одежда", icon = "Checkroom", type = TransactionType.EXPENSE.storageValue),
        CategoryEntity(id = "exp_other", name = "Прочее", icon = "MoreHoriz", type = TransactionType.EXPENSE.storageValue),
        CategoryEntity(id = "inc_salary", name = "Зарплата", icon = "AttachMoney", type = TransactionType.INCOME.storageValue),
        CategoryEntity(id = "inc_side_job", name = "Подработка", icon = "Work", type = TransactionType.INCOME.storageValue),
        CategoryEntity(id = "inc_other", name = "Прочее", icon = "MoreHoriz", type = TransactionType.INCOME.storageValue),
    )
}
