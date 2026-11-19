package dev.depish.money_time.backup

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvExportTest {

    // 19.11.2026 10:05 and 12:30 UTC.
    private val morning = 1_795_082_700_000
    private val noon = 1_795_091_400_000

    @Test
    fun `writes a spreadsheet-ready table`() {
        val csv = CsvExport.build(
            transactions = listOf(
                transaction("late", amountMinor = 123_450, categoryId = "food", timestamp = noon, note = "обед"),
                transaction("early", amountMinor = 7_700, type = "income", categoryId = "salary", timestamp = morning),
                transaction("deleted", timestamp = morning, deleted = true),
            ),
            categories = listOf(category("food", name = "Еда"), category("salary", name = "Зарплата")),
            zone = ZoneOffset.UTC,
        )

        assertEquals(
            "﻿" +
                "Дата;Время;Тип;Категория;Сумма;Заметка\r\n" +
                "19.11.2026;10:05;Доход;Зарплата;77;\r\n" +
                "19.11.2026;12:30;Расход;Еда;-1234,50;обед\r\n",
            csv,
        )
    }

    @Test
    fun `quotes free text that would break the table`() {
        val csv = CsvExport.build(
            transactions = listOf(
                transaction("a", categoryId = "missing", timestamp = noon, note = "два; \"три\"\nчетыре"),
            ),
            categories = emptyList(),
            zone = ZoneOffset.UTC,
        )

        assertEquals(
            "19.11.2026;12:30;Расход;Без категории;-10;\"два; \"\"три\"\"\nчетыре\"\r\n",
            csv.lines(1),
        )
    }

    /** Everything after the BOM and header. */
    private fun String.lines(skip: Int): String = split("\r\n", limit = skip + 1).last()
}
