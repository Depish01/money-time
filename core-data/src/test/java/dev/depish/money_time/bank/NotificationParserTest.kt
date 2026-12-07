package dev.depish.money_time.bank

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The texts are the user's real notifications. */
class NotificationParserTest {

    private val purchase = NotificationText(
        title = "-7.90 BYN",
        body = "Оплата товаров/услуг\nКарта 5.8040 Успешно Сумма: -7.90 BYN\nОстаток:3297.54 BYN\n22.11.2026 19:32:28",
    )
    private val topUp = NotificationText(
        title = "+1.00 BYN",
        body = "Перевод (Поступление)\nКарта 5.8040 Успешно Сумма: +1.00 BYN\nОстаток:3298.54 BYN\n22.11.2026 23:11:22",
    )
    private val wallet = NotificationText(title = "Mastercard Standard Nova BYN", body = "MAGAZIN GROSHYK 5,56 BYN")

    @Test
    fun `finds the amounts with currency, not dates, times or card numbers`() {
        val amounts = NotificationParser.amounts(purchase)
        assertEquals(listOf(790L, 790L, 329_754L), amounts.map { it.amountMinor })
        assertEquals(listOf(-1, -1, 0), amounts.map { it.sign })
        assertEquals("BYN", amounts[0].currency)
        assertEquals("", amounts[0].before)
        assertEquals("Сумма:", NotificationParser.lastWord(amounts[1].before))
        assertEquals(listOf("8040"), NotificationParser.cards(purchase).map { it.key })
    }

    @Test
    fun `the suggested rule reads the bank's purchases and top-ups`() {
        val rule = NotificationParser.suggest(purchase)!!
        // The title amount comes first and has nothing before it.
        assertEquals(AmountAnchor.LINE_START, rule.amountAnchor)
        assertEquals(CardSource.LABEL, rule.cardSource)
        assertEquals("Карта", rule.cardLabel)
        assertEquals(SignMode.BY_SIGN, rule.signMode)
        assertEquals(listOf("Успешно"), rule.requiredWords)

        assertEquals(ParsedOperation(790, "BYN", "expense", "8040", null), NotificationParser.parse(rule, purchase))
        assertEquals(ParsedOperation(100, "BYN", "income", "8040", null), NotificationParser.parse(rule, topUp))
    }

    @Test
    fun `a label rule skips the balance`() {
        val rule = ParseRule(AmountAnchor.LABEL, amountLabel = "Сумма:", cardSource = CardSource.LABEL, cardLabel = "Карта")
        assertEquals(790L, NotificationParser.parse(rule, purchase)?.amountMinor)
        val balanceRule = rule.copy(amountLabel = "Остаток:")
        assertEquals(329_754L, NotificationParser.parse(balanceRule, purchase)?.amountMinor)
    }

    @Test
    fun `a declined payment does not pass the required word`() {
        val rule = NotificationParser.suggest(purchase)!!
        val declined = NotificationText(
            title = "-7.90 BYN",
            body = "Оплата товаров/услуг\nКарта 5.8040 Отказ Сумма: -7.90 BYN\nОстаток:3297.54 BYN",
        )
        assertNull(NotificationParser.parse(rule, declined))
    }

    @Test
    fun `samsung wallet - merchant before the amount, card in the title`() {
        val walletRule = NotificationParser.suggest(wallet)!!
        assertEquals(AmountAnchor.AFTER_MERCHANT, walletRule.amountAnchor)
        assertEquals(SignMode.EXPENSE, walletRule.signMode)
        assertEquals(CardSource.TITLE, walletRule.cardSource)
        // Not fooled by the bank's own notifications: "Сумма:" is a label, and "+" is not an expense.
        assertNull(NotificationParser.parse(walletRule, topUp))
        assertNull(NotificationParser.parse(walletRule, purchase))
        assertEquals(
            ParsedOperation(556, "BYN", "expense", "Mastercard Standard Nova BYN", "MAGAZIN GROSHYK"),
            NotificationParser.parse(walletRule, wallet),
        )
        // A number in the merchant's name is not part of the amount.
        val pharmacy = NotificationText(wallet.title, "APTEKA N23 380,50 BYN")
        assertEquals("APTEKA N23", NotificationParser.parse(walletRule, pharmacy)?.merchant)
        assertEquals(38_050L, NotificationParser.parse(walletRule, pharmacy)?.amountMinor)
    }

    @Test
    fun `other ways banks write amounts`() {
        fun first(body: String) = NotificationParser.amounts(NotificationText("", body)).first()
        assertEquals(125_000L, first("Покупка 1 250.00 BYN").amountMinor)
        assertEquals("USD", first("Списание USD 12.50, магазин").currency)
        assertEquals(1_250L, first("Списание USD 12.50, магазин").amountMinor)
        assertEquals("BYN", first("Оплата 15,30 руб.").currency)
        assertEquals("EUR", first("Покупка 3 €").currency)
    }
}
