package dev.depish.money_time.bank

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/*
 * Everything here lives on the phone only: it is how the phone reads the bank's notifications, not
 * data to keep. Not synced, not backed up; the records made from it are.
 */

/** A [ParseRule] for one app's notifications, built by the user from [sampleTitle]/[sampleBody]. */
@Entity(tableName = "bank_rules")
data class BankRuleEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val packageName: String,
    val appLabel: String,
    val amountAnchor: String,
    val amountLabel: String,
    val cardSource: String,
    val cardLabel: String,
    val signMode: String,
    /** One per line. */
    val requiredWords: String,
    val sampleTitle: String,
    val sampleBody: String,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val rule: ParseRule
        get() = ParseRule(
            amountAnchor = AmountAnchor.fromStorage(amountAnchor),
            amountLabel = amountLabel,
            cardSource = CardSource.fromStorage(cardSource),
            cardLabel = cardLabel,
            signMode = SignMode.fromStorage(signMode),
            requiredWords = requiredWords.lines().filter { it.isNotBlank() },
        )

    fun withRule(rule: ParseRule) = copy(
        amountAnchor = rule.amountAnchor.storageValue,
        amountLabel = rule.amountLabel,
        cardSource = rule.cardSource.storageValue,
        cardLabel = rule.cardLabel,
        signMode = rule.signMode.storageValue,
        requiredWords = rule.requiredWords.joinToString("\n"),
    )
}

/**
 * A recent notification that had an amount in it, kept so the user can build a rule from one.
 * Nothing without an amount is ever stored, and these are pruned after two weeks.
 */
@Entity(tableName = "bank_captured")
data class CapturedNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val postedAt: Long,
    /**
     * Android 15 hid it: it took something in it for a one-time code ("Остаток:3297.54" looks like
     * "Код:3297") and handed the app a placeholder. Kept, without any text, so the settings can
     * explain why nothing comes from this app.
     */
    val hidden: Boolean = false,
) {
    val text: NotificationText get() = NotificationText(title, body)
}

enum class DraftStatus(val storageValue: String) { PENDING("pending"), BOOKED("booked"), DISMISSED("dismissed") }

/** An operation read from a notification, waiting for the user to book it with a category or dismiss it. */
@Entity(tableName = "bank_drafts")
data class BankDraftEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val packageName: String,
    val amountMinor: Long,
    /** As the notification named it; null if it named none we know. */
    val currency: String?,
    val type: String,
    val cardKey: String?,
    val merchant: String?,
    val postedAt: Long,
    /** Of the notification text: a notification posted again (updated) must not make a second draft. */
    val textHash: Int,
    val status: String = DraftStatus.PENDING.storageValue,
    /** A record that already looks like this one, most likely entered by hand on the watch. */
    val duplicateOfId: String? = null,
)

/** Which account a card belongs to: "8040" and "Mastercard Standard Nova BYN" may name the same one. */
@Entity(tableName = "card_accounts")
data class CardAccountEntity(
    @PrimaryKey val cardKey: String,
    val accountId: String,
)

@Dao
interface BankDao {
    // --- rules ---
    @Query("SELECT * FROM bank_rules ORDER BY createdAt")
    fun observeRules(): Flow<List<BankRuleEntity>>

    @Query("SELECT * FROM bank_rules WHERE packageName = :packageName AND enabled = 1 ORDER BY createdAt")
    suspend fun enabledRules(packageName: String): List<BankRuleEntity>

    @Query("SELECT * FROM bank_rules WHERE id = :id")
    suspend fun findRule(id: String): BankRuleEntity?

    @Upsert
    suspend fun upsertRule(rule: BankRuleEntity)

    @Query("DELETE FROM bank_rules WHERE id = :id")
    suspend fun deleteRule(id: String)

    // --- captured notifications ---
    /** Moves the app's mark of hidden notifications to [postedAt]; 0 if it has none yet. */
    @Query("UPDATE bank_captured SET postedAt = :postedAt WHERE packageName = :packageName AND hidden = 1")
    suspend fun touchHidden(packageName: String, postedAt: Long): Int

    @Query("SELECT * FROM bank_captured ORDER BY postedAt DESC")
    fun observeCaptured(): Flow<List<CapturedNotificationEntity>>

    @Query("SELECT * FROM bank_captured WHERE packageName = :packageName AND hidden = 0 ORDER BY postedAt DESC")
    suspend fun capturedFrom(packageName: String): List<CapturedNotificationEntity>

    @Query("SELECT * FROM bank_captured WHERE id = :id")
    suspend fun findCaptured(id: Long): CapturedNotificationEntity?

    @Query(
        "SELECT COUNT(*) FROM bank_captured " +
            "WHERE packageName = :packageName AND title = :title AND body = :body AND postedAt >= :since",
    )
    suspend fun countSameCaptured(packageName: String, title: String, body: String, since: Long): Int

    @Insert
    suspend fun insertCaptured(notification: CapturedNotificationEntity)

    /** Older than [before], and anything beyond the newest [keep]. */
    @Query(
        "DELETE FROM bank_captured WHERE postedAt < :before OR id NOT IN " +
            "(SELECT id FROM bank_captured ORDER BY postedAt DESC LIMIT :keep)",
    )
    suspend fun pruneCaptured(before: Long, keep: Int)

    // --- drafts ---
    @Query("SELECT * FROM bank_drafts WHERE status = 'pending' ORDER BY postedAt DESC")
    fun observePending(): Flow<List<BankDraftEntity>>

    @Query("SELECT * FROM bank_drafts WHERE id = :id")
    suspend fun findDraft(id: String): BankDraftEntity?

    @Query("SELECT * FROM bank_drafts WHERE postedAt BETWEEN :from AND :to")
    suspend fun draftsBetween(from: Long, to: Long): List<BankDraftEntity>

    @Upsert
    suspend fun upsertDraft(draft: BankDraftEntity)

    /** Only from pending, so the notification and the journal cannot both settle it. */
    @Query("UPDATE bank_drafts SET status = :status WHERE id = :id AND status = 'pending'")
    suspend fun settleDraft(id: String, status: String): Int

    @Query("DELETE FROM bank_drafts WHERE status != 'pending' AND postedAt < :before")
    suspend fun pruneDrafts(before: Long)

    // --- cards ---
    @Query("SELECT * FROM card_accounts ORDER BY cardKey")
    fun observeCards(): Flow<List<CardAccountEntity>>

    @Query("SELECT accountId FROM card_accounts WHERE cardKey = :cardKey")
    suspend fun accountFor(cardKey: String): String?

    @Upsert
    suspend fun bindCard(card: CardAccountEntity)

    @Query("DELETE FROM card_accounts WHERE cardKey = :cardKey")
    suspend fun unbindCard(cardKey: String)
}
