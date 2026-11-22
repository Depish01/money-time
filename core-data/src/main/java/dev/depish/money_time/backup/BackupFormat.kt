package dev.depish.money_time.backup

import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.DefaultAccounts
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.recurring.RecurringPaymentEntity
import dev.depish.money_time.recurring.RepeatUnit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Everything a backup file holds. Tombstones are included on purpose, see [BackupFormat]. */
class BackupContents(
    val exportedAt: Long,
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    /** Recurring payment templates, tombstones included; absent from files before they existed. */
    val recurring: List<RecurringPaymentEntity> = emptyList(),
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
 *
 * History:
 *  - 1: categories and transactions.
 *  - 2: accounts; transactions name their account, transfers have no category and carry a second
 *    account and amount. A v1 reader would choke on a transfer, hence the bump. v1 files are still
 *    read: their records belong to the default account, exactly as the v4 database migration does.
 */
object BackupFormat {

    private const val FORMAT_ID = "money-time-backup"
    const val VERSION = 2

    fun encode(contents: BackupContents): String = JSONObject().apply {
        put("format", FORMAT_ID)
        put("version", VERSION)
        put("exportedAt", contents.exportedAt)
        put("accounts", JSONArray().apply { contents.accounts.forEach { put(it.toJson()) } })
        put("categories", JSONArray().apply { contents.categories.forEach { put(it.toJson()) } })
        put("transactions", JSONArray().apply { contents.transactions.forEach { put(it.toJson()) } })
        put("recurring", JSONArray().apply { contents.recurring.forEach { put(it.toJson()) } })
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
                // Absent in v1, which had no accounts: its records fall back to the default account.
                accounts = root.optJSONArray("accounts")?.objects()?.map { it.toAccount() }.orEmpty(),
                categories = root.getJSONArray("categories").objects().map { it.toCategory() },
                transactions = root.getJSONArray("transactions").objects().map { it.toTransaction() },
                recurring = root.optJSONArray("recurring")?.objects()?.map { it.toRecurring() }.orEmpty(),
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
        put("accountId", accountId)
        put("toAccountId", toAccountId)
        put("toAmountMinor", toAmountMinor)
        put("timestamp", timestamp)
        // JSONObject drops a key whose value is null, so an absent note stays absent.
        put("note", note)
        put("updatedAt", updatedAt)
        put("deleted", deleted)
    }

    private fun AccountEntity.toJson() = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("icon", icon)
        put("currency", currency)
        put("openingBalanceMinor", openingBalanceMinor)
        put("sortOrder", sortOrder)
        put("updatedAt", updatedAt)
        put("deleted", deleted)
    }

    private fun JSONObject.toAccount() = AccountEntity(
        id = getString("id"),
        name = getString("name"),
        icon = getString("icon"),
        currency = getString("currency"),
        openingBalanceMinor = getLong("openingBalanceMinor"),
        sortOrder = getInt("sortOrder"),
        updatedAt = getLong("updatedAt"),
        deleted = getBoolean("deleted"),
        synced = false,
    )

    private fun JSONObject.toCategory(): CategoryEntity {
        val type = getString("type")
        // A category belongs to expenses or income; a transfer never has one.
        if (type == TransactionType.TRANSFER.storageValue) throw JSONException("transfer category")
        return CategoryEntity(
            id = getString("id"),
            name = getString("name"),
            icon = getString("icon"),
            type = type.requireKnownType(),
            sortOrder = getInt("sortOrder"),
            updatedAt = getLong("updatedAt"),
            deleted = getBoolean("deleted"),
            synced = false,
        )
    }

    private fun JSONObject.toTransaction(): TransactionEntity {
        val amountMinor = getLong("amountMinor")
        if (amountMinor < 0) throw JSONException("negative amount")
        val type = getString("type").requireKnownType()
        val isTransfer = type == TransactionType.TRANSFER.storageValue
        val categoryId = optStringOrNull("categoryId")
        val toAccountId = optStringOrNull("toAccountId")
        val toAmountMinor = if (isNull("toAmountMinor")) null else getLong("toAmountMinor")
        if (isTransfer && (toAccountId == null || toAmountMinor == null || toAmountMinor < 0)) {
            throw JSONException("incomplete transfer")
        }
        if (!isTransfer && categoryId == null) throw JSONException("missing category")
        return TransactionEntity(
            id = getString("id"),
            amountMinor = amountMinor,
            type = type,
            categoryId = categoryId,
            // v1 files have no accounts; see the history in the class comment.
            accountId = optStringOrNull("accountId") ?: DefaultAccounts.DEFAULT_ACCOUNT_ID,
            toAccountId = toAccountId,
            toAmountMinor = toAmountMinor,
            timestamp = getLong("timestamp"),
            note = optStringOrNull("note"),
            updatedAt = getLong("updatedAt"),
            deleted = getBoolean("deleted"),
            synced = false,
        )
    }

    private fun RecurringPaymentEntity.toJson() = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("amountMinor", amountMinor)
        put("type", type)
        put("categoryId", categoryId)
        put("accountId", accountId)
        put("repeat", repeat)
        put("startEpochDay", startEpochDay)
        put("nextIndex", nextIndex)
        put("notifiedIndex", notifiedIndex)
        put("updatedAt", updatedAt)
        put("deleted", deleted)
    }

    private fun JSONObject.toRecurring(): RecurringPaymentEntity {
        val type = getString("type").requireKnownType()
        if (type == TransactionType.TRANSFER.storageValue) throw JSONException("recurring transfer")
        val amountMinor = getLong("amountMinor")
        if (amountMinor < 0) throw JSONException("negative amount")
        return RecurringPaymentEntity(
            id = getString("id"),
            title = getString("title"),
            amountMinor = amountMinor,
            type = type,
            categoryId = getString("categoryId"),
            accountId = getString("accountId"),
            repeat = RepeatUnit.fromStorage(getString("repeat")).storageValue,
            startEpochDay = getLong("startEpochDay"),
            nextIndex = getInt("nextIndex"),
            notifiedIndex = getInt("notifiedIndex"),
            updatedAt = getLong("updatedAt"),
            deleted = getBoolean("deleted"),
        )
    }

    /** `isNull` is also true for an absent key, which is how [JSONObject.put] stores a null. */
    private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else getString(key)

    private fun String.requireKnownType(): String {
        if (TransactionType.entries.none { it.storageValue == this }) throw JSONException("unknown type $this")
        return this
    }

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
}
