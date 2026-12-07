package dev.depish.money_time.bank

import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.parseAmountMinor

/** Where in a notification the amount is, see [ParseRule]. */
enum class AmountAnchor(val storageValue: String) {
    /** After a fixed word: "Сумма: -7.90 BYN". */
    LABEL("label"),

    /** At the start of a line, nothing before it: a title like "-7.90 BYN". */
    LINE_START("line_start"),

    /** After the merchant's name, which changes every time: "MAGAZIN GROSHYK 5,56 BYN". */
    AFTER_MERCHANT("merchant");

    companion object {
        fun fromStorage(value: String) = entries.firstOrNull { it.storageValue == value } ?: LINE_START
    }
}

/** Where the card is named, so the record lands on the right account. */
enum class CardSource(val storageValue: String) {
    NONE("none"),

    /** Digits after a fixed word: "Карта 5.8040"; the last four identify the card. */
    LABEL("label"),

    /** The notification title is the card: Samsung Wallet's "Mastercard Standard Nova BYN". */
    TITLE("title");

    companion object {
        fun fromStorage(value: String) = entries.firstOrNull { it.storageValue == value } ?: NONE
    }
}

/** Expense or income. */
enum class SignMode(val storageValue: String) {
    /** "-7.90" is an expense, "+1.00" an income; no sign, an expense. */
    BY_SIGN("sign"),
    EXPENSE("expense"),
    INCOME("income");

    companion object {
        fun fromStorage(value: String) = entries.firstOrNull { it.storageValue == value } ?: BY_SIGN
    }
}

/**
 * How to read one kind of notification, built by the user from an example rather than written
 * for a particular bank: they point at the amount and the card in a real notification, and the
 * rule keeps what is fixed around them.
 */
data class ParseRule(
    val amountAnchor: AmountAnchor,
    /** The fixed word before the amount, for [AmountAnchor.LABEL]: "Сумма:". */
    val amountLabel: String = "",
    val cardSource: CardSource = CardSource.NONE,
    /** The fixed word before the card, for [CardSource.LABEL]: "Карта"; empty takes the first card-like number. */
    val cardLabel: String = "",
    val signMode: SignMode = SignMode.BY_SIGN,
    /** All must appear, so a declined payment ("Отказ") is not taken for a purchase. */
    val requiredWords: List<String> = emptyList(),
)

/** What a notification says happened. */
data class ParsedOperation(
    val amountMinor: Long,
    /** ISO code, or null when the notification names no currency we know. */
    val currency: String?,
    val type: String,
    /** "8040", or the card's name from the title; identifies the account. */
    val cardKey: String?,
    val merchant: String?,
)

/** An amount with a currency found in the text; ranges index [NotificationText.full]. */
data class AmountSpan(
    val range: IntRange,
    val amountMinor: Long,
    /** -1, 0 or +1. */
    val sign: Int,
    val currency: String?,
    /** What precedes the amount on its line, sign excluded. */
    val before: String,
)

/** A number that looks like a card: "5.8040", "*8040", "4255 **** 8040". */
data class CardSpan(val range: IntRange, val key: String, val before: String)

/** The title and body of a notification, read as one text: the title is its first line. */
class NotificationText(val title: String, val body: String) {
    val full: String = listOf(title.trim(), body.trim()).filter { it.isNotEmpty() }.joinToString("\n")
}

object NotificationParser {

    private const val CURRENCY =
        "BYN|BYR|USD|EUR|RUB|PLN|CNY|GBP|UAH|KZT|бел\\.?\\s?руб\\.?|руб\\.?|р\\.|\\$|€|₽|zł|¥|£"
    /** "7.90", "26,00", "1 250.00" (thousands separated by a plain, no-break or narrow space). */
    private const val NUMBER = "(\\d{1,3}(?:[ \\u00A0\\u202F]\\d{3})+|\\d+)(?:[.,](\\d{1,2}))?"

    /** "-7.90 BYN", "26,00 BYN", "+1 250.00 руб.". */
    private val amountThenCurrency =
        // Not after a letter: in "APTEKA N23 380,50 BYN" the amount is 380,50, not 23 380,50.
        Regex("(?<![\\p{L}\\d.,])([+\\-−–])?\\s?$NUMBER(?![\\d])\\s?($CURRENCY)(?![\\p{L}])", RegexOption.IGNORE_CASE)

    /** "USD 12.50", "$12.50", "BYN -7.90". */
    private val currencyThenAmount =
        Regex("(?<![\\p{L}])($CURRENCY)\\s?([+\\-−–])?\\s?$NUMBER(?![\\d.,]?\\d)", RegexOption.IGNORE_CASE)

    private val cardToken = Regex("[0-9*•xX.\\-]*\\d{4}")
    private val dateOrTime = Regex("\\d{1,2}[./]\\d{1,2}[./]\\d{2,4}|\\d{1,2}:\\d{2}")

    fun amounts(text: NotificationText): List<AmountSpan> {
        val full = text.full
        val found = mutableListOf<AmountSpan>()
        amountThenCurrency.findAll(full).forEach { match ->
            val minor = minor(match.groupValues[2], match.groupValues[3]) ?: return@forEach
            val numberStart = match.groups[1]?.range?.first ?: match.groups[2]!!.range.first
            found += AmountSpan(
                range = match.range,
                amountMinor = minor,
                sign = sign(match.groupValues[1]),
                currency = currencyCode(match.groupValues[4]),
                before = lineBefore(full, numberStart),
            )
        }
        currencyThenAmount.findAll(full).forEach { match ->
            if (found.any { it.range.overlaps(match.range) }) return@forEach
            val minor = minor(match.groupValues[3], match.groupValues[4]) ?: return@forEach
            found += AmountSpan(
                range = match.range,
                amountMinor = minor,
                sign = sign(match.groupValues[2]),
                currency = currencyCode(match.groupValues[1]),
                before = lineBefore(full, match.range.first),
            )
        }
        return found.sortedBy { it.range.first }
    }

    fun hasAmount(text: NotificationText): Boolean = amounts(text).isNotEmpty()

    fun cards(text: NotificationText): List<CardSpan> {
        val full = text.full
        val amountRanges = amounts(text).map { it.range }
        return Regex("\\S+").findAll(full).mapNotNull { token ->
            val value = token.value.trimEnd(',', ';', ')')
            val range = token.range.first until token.range.first + value.length
            when {
                !cardToken.matches(value) -> null
                dateOrTime.containsMatchIn(value) -> null
                amountRanges.any { it.overlaps(range) } -> null
                else -> CardSpan(range, value.takeLast(4), lineBefore(full, range.first))
            }
        }.toList()
    }

    /** Words the user may require, such as "Успешно". */
    fun words(text: NotificationText): List<String> =
        Regex("[\\p{L}][\\p{L}/()-]{2,}").findAll(text.full)
            .map { it.value.trim('(', ')') }
            .filter { it.length >= 3 && currencyCode(it) == null }
            .distinctBy { it.lowercase() }
            .take(24)
            .toList()

    /** Where [rule] finds things in [text], for highlighting them while the user builds the rule. */
    data class Located(
        val amount: AmountSpan?,
        /** The card number, or the title for [CardSource.TITLE]. */
        val card: IntRange?,
        val cardKey: String?,
        val merchant: IntRange?,
        /** Every required word is in the text. */
        val wordsPresent: Boolean,
    )

    fun locate(rule: ParseRule, text: NotificationText): Located {
        val full = text.full
        val amounts = amounts(text)
        val amount = when (rule.amountAnchor) {
            AmountAnchor.LINE_START -> amounts.firstOrNull { it.before.isBlank() }
            AmountAnchor.LABEL -> amounts.firstOrNull {
                it.before.trimEnd().endsWith(rule.amountLabel.trim(), ignoreCase = true)
            }
            // A shop's name, not a label: "Сумма: +1.00 BYN" in a bank's own text is not a purchase at "Сумма".
            AmountAnchor.AFTER_MERCHANT -> amounts.firstOrNull {
                it.before.isNotBlank() && !lastWord(it.before).endsWith(':')
            }
        }
        val merchant = if (amount != null && rule.amountAnchor == AmountAnchor.AFTER_MERCHANT) {
            val name = amount.before.trim().trimEnd(':', '-', '—', ',', '·').trim()
            val lineStart = full.lastIndexOf('\n', amount.range.first - 1) + 1
            val start = full.indexOf(name, lineStart)
            if (name.isEmpty() || start < 0) null else start until start + name.length
        } else {
            null
        }
        var cardKey: String? = null
        val card = when (rule.cardSource) {
            CardSource.NONE -> null
            CardSource.TITLE -> text.title.trim().ifBlank { null }?.let { title ->
                cardKey = title
                full.indexOf(title).let { it until it + title.length }
            }
            CardSource.LABEL -> cards(text).firstOrNull { card ->
                rule.cardLabel.isBlank() || card.before.trimEnd().endsWith(rule.cardLabel.trim(), ignoreCase = true)
            }?.let {
                cardKey = it.key
                it.range
            }
        }
        val wordsPresent = rule.requiredWords.all { full.contains(it, ignoreCase = true) }
        return Located(amount, card, cardKey, merchant, wordsPresent)
    }

    fun parse(rule: ParseRule, text: NotificationText): ParsedOperation? {
        val located = locate(rule, text)
        if (!located.wordsPresent) return null
        val amount = located.amount ?: return null
        if (amount.amountMinor <= 0L) return null
        val merchant = located.merchant?.let { text.full.substring(it.first, it.last + 1) }
        val cardKey = located.cardKey
        val type = when (rule.signMode) {
            // An explicit sign the other way means another kind of notification: a top-up read by
            // an expenses-only rule would be booked as spending.
            SignMode.EXPENSE -> if (amount.sign > 0) return null else TransactionType.EXPENSE
            SignMode.INCOME -> if (amount.sign < 0) return null else TransactionType.INCOME
            SignMode.BY_SIGN -> if (amount.sign > 0) TransactionType.INCOME else TransactionType.EXPENSE
        }.storageValue
        return ParsedOperation(amount.amountMinor, amount.currency, type, cardKey, merchant)
    }

    // --- building a rule from an example ---

    /** How the amount is anchored if the user picks [span]: a word ending in ':' is a label, other text a merchant. */
    fun anchorFor(span: AmountSpan): AmountAnchor = when {
        span.before.isBlank() -> AmountAnchor.LINE_START
        lastWord(span.before).endsWith(':') -> AmountAnchor.LABEL
        else -> AmountAnchor.AFTER_MERCHANT
    }

    /** The fixed word before [before]'s end: "Карта 5.8040 Успешно Сумма: " gives "Сумма:". */
    fun lastWord(before: String): String = before.trimEnd().substringAfterLast(' ').substringAfterLast('\n')

    /**
     * A first guess at the rule for a notification, which the user then corrects: the first amount
     * that is not a balance, the first card after a word, the sign if the amount has one, and
     * "успешно" if the text says so.
     */
    fun suggest(text: NotificationText): ParseRule? {
        val amounts = amounts(text)
        val amount = amounts.firstOrNull { !isBalance(it.before) } ?: amounts.firstOrNull() ?: return null
        val anchor = anchorFor(amount)
        val card = cards(text).firstOrNull()
        // No card number, and a title that is not an amount: like Samsung Wallet, the title names the card.
        val titleIsCard = card == null && text.title.isNotBlank() &&
            amounts.none { it.range.first < text.title.trim().length }
        return ParseRule(
            amountAnchor = anchor,
            amountLabel = if (anchor == AmountAnchor.LABEL) lastWord(amount.before) else "",
            cardSource = when {
                card != null -> CardSource.LABEL
                titleIsCard -> CardSource.TITLE
                else -> CardSource.NONE
            },
            cardLabel = card?.let { lastWord(it.before) }.orEmpty(),
            signMode = if (amount.sign != 0) SignMode.BY_SIGN else SignMode.EXPENSE,
            requiredWords = words(text).filter { SUCCESS.containsMatchIn(it) }.take(1),
        )
    }

    private val SUCCESS = Regex("успешн|одобрен|approved|success", RegexOption.IGNORE_CASE)
    private val BALANCE = Regex("остат|доступн|баланс|balance|available|лимит", RegexOption.IGNORE_CASE)

    private fun isBalance(before: String) = BALANCE.containsMatchIn(lastWord(before))

    private fun minor(integer: String, fraction: String): Long? =
        parseAmountMinor(integer.filter(Char::isDigit) + if (fraction.isEmpty()) "" else ".$fraction")

    private fun sign(value: String) = when (value) {
        "+" -> 1
        "-", "−", "–" -> -1
        else -> 0
    }

    private fun lineBefore(full: String, index: Int): String {
        val lineStart = full.lastIndexOf('\n', index - 1) + 1
        return full.substring(lineStart, index)
    }

    /** ISO code for a currency as banks write it, or null if it is not one. */
    fun currencyCode(token: String): String? {
        val t = token.trim().lowercase().replace(" ", "")
        return when {
            t == "byn" || t == "byr" || t.startsWith("руб") || t == "р." || t.startsWith("бел") -> "BYN"
            t == "usd" || t == "$" -> "USD"
            t == "eur" || t == "€" -> "EUR"
            t == "rub" || t == "₽" -> "RUB"
            t == "pln" || t == "zł" -> "PLN"
            t == "cny" || t == "¥" -> "CNY"
            t == "gbp" || t == "£" -> "GBP"
            t == "uah" -> "UAH"
            t == "kzt" -> "KZT"
            else -> null
        }
    }

    private fun IntRange.overlaps(other: IntRange) = first <= other.last && other.first <= last
}
