package dev.depish.money_time.backup

import dev.depish.money_time.data.DefaultAccounts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFormatTest {

    @Test
    fun `everything written is read back unchanged`() {
        val contents = BackupContents(
            exportedAt = 1_763_500_000_000,
            accounts = listOf(
                account("card", name = "Карта", openingBalanceMinor = 125_000),
                account("usd", name = "Доллары", currency = "USD", deleted = true),
            ),
            categories = listOf(
                category("food", name = "Еда"),
                category("old", name = "Старое", deleted = true, updatedAt = 5),
                category("salary", type = "income"),
            ),
            transactions = listOf(
                transaction("a", amountMinor = 1_999, accountId = "card", note = "кофе; с \"молоком\"\nи сахаром"),
                transaction("b", amountMinor = 0, note = null),
                transaction("c", type = "income", categoryId = "salary", deleted = true, updatedAt = 42),
                transfer("t", from = "card", amountMinor = 33_000, to = "usd", toAmountMinor = 10_000),
            ),
        )

        val decoded = BackupFormat.decode(BackupFormat.encode(contents))

        assertEquals(contents.exportedAt, decoded.exportedAt)
        assertEquals(contents.accounts, decoded.accounts)
        assertEquals(contents.categories, decoded.categories)
        assertEquals(contents.transactions, decoded.transactions)
    }

    @Test
    fun `a version 1 file is read onto the default account`() {
        val v1 = """{"format":"money-time-backup","version":1,"exportedAt":5,
            "categories":[{"id":"food","name":"Еда","icon":"ShoppingCart","type":"expense",
                "sortOrder":0,"updatedAt":1,"deleted":false}],
            "transactions":[{"id":"a","amountMinor":7700,"type":"expense","categoryId":"food",
                "timestamp":1,"updatedAt":1,"deleted":false}]}"""

        val decoded = BackupFormat.decode(v1)

        assertTrue(decoded.accounts.isEmpty())
        val record = decoded.transactions.single()
        assertEquals(DefaultAccounts.DEFAULT_ACCOUNT_ID, record.accountId)
        assertNull(record.toAccountId)
    }

    @Test
    fun `refuses files that are not a backup`() {
        assertThrows(BackupFormatException::class.java) { BackupFormat.decode("") }
        assertThrows(BackupFormatException::class.java) { BackupFormat.decode("Дата;Сумма") }
        assertThrows(BackupFormatException::class.java) { BackupFormat.decode("""{"version":1}""") }
    }

    @Test
    fun `refuses a file from a newer app instead of misreading it`() {
        val newer = """{"format":"money-time-backup","version":${BackupFormat.VERSION + 1},
            "exportedAt":0,"categories":[],"transactions":[]}"""
        val error = assertThrows(BackupFormatException::class.java) { BackupFormat.decode(newer) }
        assertEquals("Копия сделана более новой версией приложения — сначала обновите его", error.message)
    }

    @Test
    fun `refuses damaged records`() {
        fun file(transaction: String) =
            """{"format":"money-time-backup","version":2,"exportedAt":0,"accounts":[],"categories":[],
                "transactions":[$transaction]}"""

        val fields = """"id":"a","accountId":"x","timestamp":1,"updatedAt":1,"deleted":false"""
        val expense = """{$fields,"type":"expense","categoryId":"c","amountMinor":5}"""
        // Sanity check: the record is accepted as it is.
        BackupFormat.decode(file(expense))

        fun assertRefused(transaction: String) {
            assertThrows(BackupFormatException::class.java) { BackupFormat.decode(file(transaction)) }
        }
        assertRefused("""{$fields,"type":"expense","categoryId":"c"}""")
        assertRefused("""{$fields,"type":"expense","categoryId":"c","amountMinor":-5}""")
        assertRefused("""{$fields,"type":"gift","categoryId":"c","amountMinor":5}""")
        // An expense without a category, or a transfer without its target, would break totals.
        assertRefused("""{$fields,"type":"expense","amountMinor":5}""")
        assertRefused("""{$fields,"type":"transfer","amountMinor":5,"toAccountId":"y"}""")
        assertRefused("""{$fields,"type":"transfer","amountMinor":5,"toAmountMinor":5}""")
    }
}
