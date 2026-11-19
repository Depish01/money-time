package dev.depish.money_time.backup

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
 *  - the amount is a bare number with a decimal comma and a plain `-` for expenses, so the column
 *    can be summed as is. The direction is also spelled out in its own column.
 *
 * This is an export, not a backup: it cannot be read back. [BackupFormat] is for that.
 */
object CsvExport {

    private const val BOM = '﻿'
    private const val SEPARATOR = ';'
    private const val LINE_END = "\r\n"

    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    fun build(
        transactions: List<TransactionEntity>,
        categories: List<CategoryEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val categoriesById = categories.associateBy { it.id }
        val builder = StringBuilder()
        builder.append(BOM)
        builder.appendRow("Дата", "Время", "Тип", "Категория", "Сумма", "Заметка")
        transactions
            .filterNot { it.deleted }
            .sortedBy { it.timestamp }
            .forEach { transaction ->
                val moment = Instant.ofEpochMilli(transaction.timestamp).atZone(zone)
                val isExpense = transaction.type == TransactionType.EXPENSE.storageValue
                builder.appendRow(
                    dateFormat.format(moment),
                    timeFormat.format(moment),
                    if (isExpense) "Расход" else "Доход",
                    categoriesById[transaction.categoryId]?.name ?: "Без категории",
                    plainAmount(if (isExpense) -transaction.amountMinor else transaction.amountMinor),
                    transaction.note.orEmpty(),
                )
            }
        return builder.toString()
    }

    /** "-1234,50" or "77": no grouping and no currency, or the spreadsheet sees text instead of a number. */
    private fun plainAmount(amountMinor: Long): String {
        val sign = if (amountMinor < 0) "-" else ""
        val magnitude = if (amountMinor < 0) -amountMinor else amountMinor
        val rubles = magnitude / KOPECKS_PER_RUBLE
        val kopecks = magnitude % KOPECKS_PER_RUBLE
        return if (kopecks == 0L) "$sign$rubles" else "$sign$rubles,${kopecks.toString().padStart(2, '0')}"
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
