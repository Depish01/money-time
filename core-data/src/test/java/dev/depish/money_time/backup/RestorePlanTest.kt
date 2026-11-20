package dev.depish.money_time.backup

import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlanTest {

    private fun backup(
        accounts: List<AccountEntity> = emptyList(),
        categories: List<CategoryEntity> = emptyList(),
        transactions: List<TransactionEntity> = emptyList(),
    ) = BackupContents(exportedAt = 0, accounts = accounts, categories = categories, transactions = transactions)

    private fun plan(
        contents: BackupContents,
        localAccounts: List<AccountEntity> = emptyList(),
        localCategories: List<CategoryEntity> = emptyList(),
        localTransactions: List<TransactionEntity> = emptyList(),
    ) = RestorePlan.of(contents, localAccounts, localCategories, localTransactions)

    @Test
    fun `restoring onto an empty device adds live records and archived accounts and categories`() {
        val plan = plan(
            backup(
                accounts = listOf(account("card"), account("closed", deleted = true)),
                categories = listOf(category("food"), category("old", deleted = true)),
                transactions = listOf(transaction("a"), transaction("gone", deleted = true)),
            ),
        )

        // Archived ones are restored: old records still need their names and currencies.
        assertEquals(listOf("card", "closed"), plan.accounts.map { it.id })
        assertEquals(listOf("food", "old"), plan.categories.map { it.id })
        // A deleted transaction the device never had is not worth a row.
        assertEquals(listOf("a"), plan.transactions.map { it.id })
        assertEquals(1, plan.transactionsAdded)
        assertEquals(0, plan.transactionsUpdated)
        assertEquals(1, plan.categoriesAdded)
        assertEquals(1, plan.accountsAdded)
    }

    @Test
    fun `the newer edit wins on either side`() {
        val plan = plan(
            backup(
                transactions = listOf(
                    transaction("older-in-backup", amountMinor = 100, updatedAt = 10),
                    transaction("newer-in-backup", amountMinor = 200, updatedAt = 30),
                    transaction("deleted-later-on-device", updatedAt = 10),
                ),
            ),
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
            accounts = listOf(account("card")),
            categories = listOf(category("food")),
            transactions = listOf(
                transaction("a", accountId = "card"),
                transaction("b", updatedAt = 99),
                transfer("t", from = "card", amountMinor = 500, to = "acc_default", toAmountMinor = 500),
            ),
        )
        val first = plan(contents)

        val second = plan(contents, first.accounts, first.categories, first.transactions)

        assertTrue(second.isEmpty)
    }

    @Test
    fun `a newer stamp on identical content is not a change`() {
        val plan = plan(
            backup(
                accounts = listOf(account("acc_default", name = "Основной", updatedAt = 1_700_000_000_000)),
                categories = listOf(category("exp_groceries", name = "Продукты", updatedAt = 1_700_000_000_000)),
                transactions = listOf(transaction("a", updatedAt = 50)),
            ),
            localAccounts = listOf(account("acc_default", name = "Основной", updatedAt = 0)),
            localCategories = listOf(category("exp_groceries", name = "Продукты", updatedAt = 0)),
            localTransactions = listOf(transaction("a", updatedAt = 10)),
        )

        assertTrue(plan.isEmpty)
    }

    @Test
    fun `a renamed seed beats the untouched seed of a fresh install`() {
        // Seeds are stamped 0 ("never edited"), so any real edit in a backup is newer.
        val plan = plan(
            backup(
                accounts = listOf(account("acc_default", name = "Карта", updatedAt = 1_700_000_000_000)),
                categories = listOf(category("exp_groceries", name = "Еда", updatedAt = 1_700_000_000_000)),
            ),
            localAccounts = listOf(account("acc_default", name = "Основной", updatedAt = 0)),
            localCategories = listOf(category("exp_groceries", name = "Продукты", updatedAt = 0)),
        )

        assertEquals("Карта", plan.accounts.single().name)
        assertEquals("Еда", plan.categories.single().name)
        assertEquals(1, plan.accountsUpdated)
        assertEquals(1, plan.categoriesUpdated)
    }
}
