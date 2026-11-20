package dev.depish.money_time.format

/** A currency an account can hold. [label] follows the amount: "100 $", "1 250 руб.". */
data class Currency(val code: String, val label: String, val name: String)

/**
 * The currencies an account can be opened in. Every one of them has two-digit minor units, which
 * the whole app relies on (see [KOPECKS_PER_RUBLE]), and an official rate at the National Bank of
 * Belarus, so any of them can be converted into [BASE].
 */
object Currencies {

    /** Totals and statistics are shown in this currency; rates are quoted against it. */
    const val BASE = "BYN"

    val supported: List<Currency> = listOf(
        // Unicode has no sign for BYN (₽ is the Russian ruble), so its label is written out.
        Currency(BASE, "руб.", "Белорусский рубль"),
        Currency("USD", "$", "Доллар США"),
        Currency("EUR", "€", "Евро"),
        Currency("RUB", "₽", "Российский рубль"),
        Currency("PLN", "zł", "Польский злотый"),
        Currency("CNY", "¥", "Китайский юань"),
        Currency("GBP", "£", "Фунт стерлингов"),
        Currency("UAH", "₴", "Украинская гривна"),
        Currency("KZT", "₸", "Казахстанский тенге"),
    )

    private val byCode = supported.associateBy { it.code }

    fun isSupported(code: String): Boolean = code in byCode

    /** The code itself for anything unknown, so an amount is never shown without its currency. */
    fun label(code: String): String = byCode[code]?.label ?: code

    fun name(code: String): String = byCode[code]?.name ?: code
}
