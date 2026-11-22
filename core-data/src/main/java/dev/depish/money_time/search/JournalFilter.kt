package dev.depish.money_time.search

import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.KOPECKS_PER_RUBLE
import dev.depish.money_time.format.parseAmountMinor
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/** Whole days, both ends included: "from 1 to 17 September" means what it says. */
data class JournalPeriod(val start: LocalDate, val endInclusive: LocalDate) {
    init {
        require(!endInclusive.isBefore(start)) { "Period ends before it starts: $start..$endInclusive" }
    }

    fun contains(timestampMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val date = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
        return !date.isBefore(start) && !date.isAfter(endInclusive)
    }

    /** Non-null when the period is exactly one calendar month. */
    val wholeMonth: YearMonth?
        get() = YearMonth.from(start).takeIf { start.dayOfMonth == 1 && endInclusive == it.atEndOfMonth() }

    /** Non-null when the period is exactly one calendar year. */
    val wholeYear: Int?
        get() = start.year.takeIf {
            start == LocalDate.of(it, 1, 1) && endInclusive == LocalDate.of(it, 12, 31)
        }

    companion object {
        fun month(month: YearMonth) = JournalPeriod(month.atDay(1), month.atEndOfMonth())

        fun year(year: Int) = JournalPeriod(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
    }
}

/**
 * What the phone journal is narrowed down to. Every set condition must hold; an empty filter lets
 * everything through.
 */
data class JournalFilter(
    /** Free text: words of a note, a category or an account name, or an amount. */
    val query: String = "",
    /** A [TransactionType.storageValue], or null for every type. */
    val type: String? = null,
    /** Matches either side of a transfer: money that left the account and money that came in. */
    val accountId: String? = null,
    val categoryId: String? = null,
    val period: JournalPeriod? = null,
) {
    val isActive: Boolean
        get() = query.isNotBlank() || type != null || accountId != null || categoryId != null || period != null

    /**
     * [categoryName] and the account names are resolved by the caller, since the record only holds
     * ids. Archived categories and accounts are still found by name.
     */
    fun matches(
        transaction: TransactionEntity,
        categoryName: String?,
        accountName: String?,
        toAccountName: String?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (type != null && transaction.type != type) return false
        if (categoryId != null && transaction.categoryId != categoryId) return false
        if (accountId != null && transaction.accountId != accountId && transaction.toAccountId != accountId) return false
        if (period != null && !period.contains(transaction.timestamp, zone)) return false
        if (query.isBlank()) return true

        val isTransfer = transaction.type == TransactionType.TRANSFER.storageValue
        val text = listOfNotNull(
            transaction.note,
            categoryName,
            accountName,
            toAccountName,
            // So that typing "перевод" finds transfers, which have no category to match.
            "перевод".takeIf { isTransfer },
        ).joinToString(" ") { normalize(it) }
        val amounts = listOfNotNull(transaction.amountMinor, transaction.toAmountMinor)

        // "1 234,50" is one amount, though it has a space in it.
        if (amountMatches(query.trim(), amounts)) return true
        return query.trim().split(WHITESPACE).all { word ->
            normalize(word) in text || amountMatches(word, amounts)
        }
    }

    private fun amountMatches(text: String, amounts: List<Long>): Boolean {
        val wanted = parseAmountMinor(text) ?: return false
        val hasFraction = text.contains(',') || text.contains('.')
        return amounts.any { amount ->
            // "12" finds 12 руб. and 12,40 руб. alike: a whole number is how people remember a price.
            if (hasFraction) amount == wanted else amount / KOPECKS_PER_RUBLE == wanted / KOPECKS_PER_RUBLE
        }
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
        val RUSSIAN: Locale = Locale.forLanguageTag("ru")

        /** Case and "ё" do not matter: "Ёлка" is found by "елка". */
        fun normalize(text: String): String = text.lowercase(RUSSIAN).replace('ё', 'е')
    }
}
