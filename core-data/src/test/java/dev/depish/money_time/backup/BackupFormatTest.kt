package dev.depish.money_time.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupFormatTest {

    @Test
    fun `everything written is read back unchanged`() {
        val contents = BackupContents(
            exportedAt = 1_763_500_000_000,
            categories = listOf(
                category("food", name = "Еда"),
                category("old", name = "Старое", deleted = true, updatedAt = 5),
                category("salary", type = "income"),
            ),
            transactions = listOf(
                transaction("a", amountMinor = 1_999, note = "кофе; с \"молоком\"\nи сахаром"),
                transaction("b", amountMinor = 0, note = null),
                transaction("c", type = "income", categoryId = "salary", deleted = true, updatedAt = 42),
            ),
        )

        val decoded = BackupFormat.decode(BackupFormat.encode(contents))

        assertEquals(contents.exportedAt, decoded.exportedAt)
        assertEquals(contents.categories, decoded.categories)
        assertEquals(contents.transactions, decoded.transactions)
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
        fun withTransaction(json: String) =
            """{"format":"money-time-backup","version":1,"exportedAt":0,"categories":[],"transactions":[$json]}"""

        val valid = """"id":"a","type":"expense","categoryId":"c","timestamp":1,"updatedAt":1,"deleted":false"""
        // Sanity check: the record is accepted once it is complete.
        BackupFormat.decode(withTransaction("""{$valid,"amountMinor":5}"""))

        assertThrows(BackupFormatException::class.java) { BackupFormat.decode(withTransaction("{$valid}")) }
        assertThrows(BackupFormatException::class.java) {
            BackupFormat.decode(withTransaction("""{$valid,"amountMinor":-5}"""))
        }
        assertThrows(BackupFormatException::class.java) {
            BackupFormat.decode(withTransaction("""{$valid,"amountMinor":5}""".replace("expense", "transfer")))
        }
    }
}
