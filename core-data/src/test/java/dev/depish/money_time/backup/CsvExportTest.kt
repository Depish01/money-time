package dev.depish.money_time.backup

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvExportTest {

    // 19.11.2026 10:05 and 12:30 UTC.
    private val morning = 1_795_082_700_000
    private val noon = 1_795_091_400_000

    private val accounts = listOf(
        account("card", name = "Карта"),
        account("usd", name = "Доллары", currency = "USD"),
    )

    @Test
    fun `writes a spreadsheet-ready table`() {
        val csv = CsvExport.build(
            transactions = listOf(
                transaction("late", amountMinor = 123_450, accountId = "card", timestamp = noon, note = "обед"),
                transaction(
                    "early", amountMinor = 7_700, type = "income", categoryId = "salary",
                    accountId = "card", timestamp = morning,
                ),
                transaction("deleted", timestamp = morning, deleted = true),
            ),
            categories = listOf(category("food", name = "Еда"), category("salary", name = "Зарплата")),
            accounts = accounts,
            zone = ZoneOffset.UTC,
        )

        assertEquals(
            "﻿" +
                "Дата;Время;Тип;Счёт;Категория;Сумма;Валюта;Заметка\r\n" +
                "19.11.2026;10:05;Доход;Карта;Зарплата;77;BYN;\r\n" +
                "19.11.2026;12:30;Расход;Карта;Еда;-1234,50;BYN;обед\r\n",
            csv,
        )
    }

    @Test
    fun `a transfer becomes one row out and one row in, each in its own currency`() {
        val csv = CsvExport.build(
            transactions = listOf(
                transfer("t", from = "card", amountMinor = 33_000, to = "usd", toAmountMinor = 10_000, timestamp = noon),
            ),
            categories = emptyList(),
            accounts = accounts,
            zone = ZoneOffset.UTC,
        )

        assertEquals(
            "19.11.2026;12:30;Перевод;Карта;→ Доллары;-330;BYN;\r\n" +
                "19.11.2026;12:30;Перевод;Доллары;← Карта;100;USD;\r\n",
            csv.afterHeader(),
        )
    }

    @Test
    fun `quotes free text that would break the table`() {
        val csv = CsvExport.build(
            transactions = listOf(
                transaction("a", categoryId = "missing", accountId = "card", timestamp = noon, note = "два; \"три\"\nчетыре"),
            ),
            categories = emptyList(),
            accounts = accounts,
            zone = ZoneOffset.UTC,
        )

        assertEquals(
            "19.11.2026;12:30;Расход;Карта;Без категории;-10;BYN;\"два; \"\"три\"\"\nчетыре\"\r\n",
            csv.afterHeader(),
        )
    }

    private fun String.afterHeader(): String = split("\r\n", limit = 2).last()
}
