package dev.depish.money_time.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlanTest {

    private fun backup(
        categories: List<dev.depish.money_time.data.CategoryEntity> = emptyList(),
        transactions: List<dev.depish.money_time.data.TransactionEntity> = emptyList(),
    ) = BackupContents(exportedAt = 0, categories = categories, transactions = transactions)

    @Test
    fun `restoring onto an empty device adds live records and archived categories`() {
        val plan = RestorePlan.of(
            backup(
                categories = listOf(category("food"), category("old", deleted = true)),
                transactions = listOf(transaction("a"), transaction("gone", deleted = true)),
            ),
            localCategories = emptyList(),
            localTransactions = emptyList(),
        )

        // The archived category is restored: old records still need its name.
        assertEquals(listOf("food", "old"), plan.categories.map { it.id })
        // A deleted transaction the device never had is not worth a row.
        assertEquals(listOf("a"), plan.transactions.map { it.id })
        assertEquals(1, plan.transactionsAdded)
        assertEquals(0, plan.transactionsUpdated)
        assertEquals(1, plan.categoriesAdded)
    }

    @Test
    fun `the newer edit wins on either side`() {
        val plan = RestorePlan.of(
            backup(
                transactions = listOf(
                    transaction("older-in-backup", amountMinor = 100, updatedAt = 10),
                    transaction("newer-in-backup", amountMinor = 200, updatedAt = 30),
                    transaction("deleted-later-on-device", updatedAt = 10),
                ),
            ),
            localCategories = emptyList(),
            localTransactions = listOf(
                transaction("older-in-backup", amountMinor = 111, updatedAt = 20),
                transaction("newer-in-backup", amountMinor = 222, updatedAt = 20),
                transaction("deleted-later-on-device", updatedAt = 20, deleted = true),
            ),
        )

        assertEquals(listOf("newer-in-backup"), plan.transactions.map { it.id })
        assertEquals(200L, plan.transactions.single().amountMinor)
        assertEquals(0, plan.transactionsAdded)
        assertEquals(1, plan.transactionsUpdated)
    }

    @Test
    fun `restoring the same backup twice changes nothing the second time`() {
        val contents = backup(
            categories = listOf(category("food")),
            transactions = listOf(transaction("a"), transaction("b", updatedAt = 99)),
        )
        val first = RestorePlan.of(contents, emptyList(), emptyList())

        val second = RestorePlan.of(contents, first.categories, first.transactions)

        assertTrue(second.isEmpty)
    }

    @Test
    fun `a newer stamp on identical content is not a change`() {
        val plan = RestorePlan.of(
            backup(
                categories = listOf(category("exp_groceries", name = "Продукты", updatedAt = 1_700_000_000_000)),
                transactions = listOf(transaction("a", updatedAt = 50)),
            ),
            localCategories = listOf(category("exp_groceries", name = "Продукты", updatedAt = 0)),
            localTransactions = listOf(transaction("a", updatedAt = 10)),
        )

        assertTrue(plan.isEmpty)
        assertEquals(0, plan.categoriesUpdated)
        assertEquals(0, plan.transactionsUpdated)
    }

    @Test
    fun `a renamed seed category beats the untouched seed of a fresh install`() {
        // Seeds are stamped 0 ("never edited"), so any real edit in a backup is newer.
        val plan = RestorePlan.of(
            backup(categories = listOf(category("exp_groceries", name = "Еда", updatedAt = 1_700_000_000_000))),
            localCategories = listOf(category("exp_groceries", name = "Продукты", updatedAt = 0)),
            localTransactions = emptyList(),
        )

        assertEquals("Еда", plan.categories.single().name)
        assertEquals(1, plan.categoriesUpdated)
    }
}
