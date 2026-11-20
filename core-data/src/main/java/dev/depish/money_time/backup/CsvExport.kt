package dev.depish.money_time.backup

import dev.depish.money_time.data.AccountEntity
import dev.depish.money_time.data.CategoryEntity
import dev.depish.money_time.data.TransactionEntity
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.KOPECKS_PER_RUBLE
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * A spreadsheet-friendly export, one row per live transaction, oldest first.
 *
 * Tuned for Excel and Google Sheets with Russian regional settings, so the file opens with a
 * double click instead of the import wizard:
 *  - `;` separates columns, because `,` is the decimal separator there;
 *  - a UTF-8 byte order mark, without which Excel reads the Cyrillic as cp1251 garbage;
 *  - the amount is a bare number with a decimal comma and a plain `-` for money leaving an
 *    account, so it can be summed as is. The direction is also spelled out in its own column.
 *
 * Amounts are in their account's currency, named in a column of its own; summing across
 * currencies is up to the reader. A transfer becomes two rows — out of one account, into the other
 * — so that filtering by account and summing gives that account's movement.
 *
 * This is an export, not a backup: it cannot be read back. [BackupFormat] is for that.
 */
object CsvExport {

    private const val BOM = '\uFEFF'
    private const val SEPARATOR = ';'
    private const val LINE_END = "\r\n"

    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    fun build(
        transactions: List<TransactionEntity>,
        categories: List<CategoryEntity>,
        accounts: List<AccountEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val categoriesById = categories.associateBy { it.id }
        val accountsById = accounts.associateBy { it.id }
        fun accountName(id: String?) = id?.let { accountsById[it]?.name } ?: "Без счёта"
        fun currency(id: String?) = id?.let { accountsById[it]?.currency }.orEmpty()

        val builder = StringBuilder()
        builder.append(BOM)
        builder.appendRow("Дата", "Время", "Тип", "Счёт", "Категория", "Сумма", "Валюта", "Заметка")
        transactions
            .filterNot { it.deleted }
            .sortedBy { it.timestamp }
            .forEach { transaction ->
                val moment = Instant.ofEpochMilli(transaction.timestamp).atZone(zone)
                val date = dateFormat.format(moment)
                val time = timeFormat.format(moment)
                val note = transaction.note.orEmpty()
                when (transaction.type) {
                    TransactionType.TRANSFER.storageValue -> {
                        val from = transaction.accountId
                        val to = transaction.toAccountId
                        builder.appendRow(
                            date, time, "Перевод", accountName(from), "→ ${accountName(to)}",
                            plainAmount(-transaction.amountMinor), currency(from), note,
                        )
                        builder.appendRow(
                            date, time, "Перевод", accountName(to), "← ${accountName(from)}",
                            plainAmount(transaction.toAmountMinor ?: 0), currency(to), note,
                        )
                    }
                    else -> {
                        val isExpense = transaction.type == TransactionType.EXPENSE.storageValue
                        builder.appendRow(
                            date,
                            time,
                            if (isExpense) "Расход" else "Доход",
                            accountName(transaction.accountId),
                            transaction.categoryId?.let { categoriesById[it]?.name } ?: "Без категории",
                            plainAmount(if (isExpense) -transaction.amountMinor else transaction.amountMinor),
                            currency(transaction.accountId),
                            note,
                        )
                    }
                }
            }
        return builder.toString()
    }

    /** "-1234,50" or "77": no grouping and no currency, or the spreadsheet sees text instead of a number. */
    private fun plainAmount(amountMinor: Long): String {
        val sign = if (amountMinor < 0) "-" else ""
        val magnitude = if (amountMinor < 0) -amountMinor else amountMinor
        val units = magnitude / KOPECKS_PER_RUBLE
        val cents = magnitude % KOPECKS_PER_RUBLE
        return if (cents == 0L) "$sign$units" else "$sign$units,${cents.toString().padStart(2, '0')}"
    }

    private fun StringBuilder.appendRow(vararg cells: String) {
        cells.forEachIndexed { index, cell ->
            if (index > 0) append(SEPARATOR)
            append(escape(cell))
        }
        append(LINE_END)
    }

    /** RFC 4180 quoting; a note is free text and may contain the separator, quotes or line breaks. */
    private fun escape(cell: String): String =
        if (cell.any { it == SEPARATOR || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + cell.replace("\"", "\"\"") + "\""
        } else {
            cell
        }
}
