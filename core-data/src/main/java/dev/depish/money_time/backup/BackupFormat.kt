package dev.depish.money_time.backup

import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Everything a backup file holds. Tombstones are included on purpose, see [BackupFormat]. */
class BackupContents(
    val exportedAt: Long,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
)

/** A file that is not a backup, is damaged, or comes from a newer app. [message] is shown to the user. */
class BackupFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The backup file: plain JSON, so it can be inspected or repaired by hand and needs no library.
 *
 * Every field the merge needs is kept, including `updatedAt` and deleted rows. Restoring merges
 * last-write-wins like the sync does; without the tombstones an old backup would bring back a
 * record that was deleted after it was taken. `synced` is not stored: it describes one device's
 * outbox, not the data.
 *
 * Fields may be added in later versions; a reader ignores what it does not know. [VERSION] only
 * goes up when an old reader would misread a new file, and such a file is then refused.
 */
object BackupFormat {

    private const val FORMAT_ID = "money-time-backup"
    const val VERSION = 1

    fun encode(contents: BackupContents): String = JSONObject().apply {
        put("format", FORMAT_ID)
        put("version", VERSION)
        put("exportedAt", contents.exportedAt)
        put("categories", JSONArray().apply { contents.categories.forEach { put(it.toJson()) } })
        put("transactions", JSONArray().apply { contents.transactions.forEach { put(it.toJson()) } })
    }.toString(1)

    fun decode(text: String): BackupContents {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw BackupFormatException("Это не файл резервной копии Money Time", e)
        }
        if (root.optString("format") != FORMAT_ID) {
            throw BackupFormatException("Это не файл резервной копии Money Time")
        }
        if (root.optInt("version", Int.MAX_VALUE) > VERSION) {
            throw BackupFormatException("Копия сделана более новой версией приложения — сначала обновите его")
        }
        return try {
            BackupContents(
                exportedAt = root.getLong("exportedAt"),
                categories = root.getJSONArray("categories").objects().map { it.toCategory() },
                transactions = root.getJSONArray("transactions").objects().map { it.toTransaction() },
            )
        } catch (e: JSONException) {
            throw BackupFormatException("Файл копии повреждён", e)
        }
    }

    private fun CategoryEntity.toJson() = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("icon", icon)
        put("type", type)
        put("sortOrder", sortOrder)
        put("updatedAt", updatedAt)
        put("deleted", deleted)
    }

    private fun TransactionEntity.toJson() = JSONObject().apply {
        put("id", id)
        put("amountMinor", amountMinor)
        put("type", type)
        put("categoryId", categoryId)
        put("timestamp", timestamp)
        // JSONObject drops a key whose value is null, so an absent note stays absent.
        put("note", note)
        put("updatedAt", updatedAt)
        put("deleted", deleted)
    }

    private fun JSONObject.toCategory() = CategoryEntity(
        id = getString("id"),
        name = getString("name"),
        icon = getString("icon"),
        type = getString("type").requireKnownType(),
        sortOrder = getInt("sortOrder"),
        updatedAt = getLong("updatedAt"),
        deleted = getBoolean("deleted"),
        synced = false,
    )

    private fun JSONObject.toTransaction(): TransactionEntity {
        val amountMinor = getLong("amountMinor")
        if (amountMinor < 0) throw JSONException("negative amount")
        return TransactionEntity(
            id = getString("id"),
            amountMinor = amountMinor,
            type = getString("type").requireKnownType(),
            categoryId = getString("categoryId"),
            timestamp = getLong("timestamp"),
            note = if (isNull("note")) null else getString("note"),
            updatedAt = getLong("updatedAt"),
            deleted = getBoolean("deleted"),
            synced = false,
        )
    }

    private fun String.requireKnownType(): String {
        if (TransactionType.entries.none { it.storageValue == this }) throw JSONException("unknown type $this")
        return this
    }

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
}
