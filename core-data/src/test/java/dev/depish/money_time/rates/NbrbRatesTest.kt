package dev.depish.money_time.rates

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NbrbRatesTest {

    /** Shape of a real reply of api.nbrb.by/exrates/rates?periodicity=0, shortened. */
    private val reply = """
        [
          {"Cur_ID":431,"Date":"2026-11-20T00:00:00","Cur_Abbreviation":"USD","Cur_Scale":1,
           "Cur_Name":"Доллар США","Cur_OfficialRate":3.2405},
          {"Cur_ID":456,"Date":"2026-11-20T00:00:00","Cur_Abbreviation":"RUB","Cur_Scale":100,
           "Cur_Name":"Российских рублей","Cur_OfficialRate":3.481},
          {"Cur_ID":440,"Date":"2026-11-20T00:00:00","Cur_Abbreviation":"AUD","Cur_Scale":1,
           "Cur_Name":"Австралийский доллар","Cur_OfficialRate":2.1}
        ]
    """

    @Test
    fun `keeps supported currencies with their scale and exact rate`() {
        val rates = NbrbRates.parse(reply, fetchedAt = 42)

        assertEquals(
            listOf(
                ExchangeRateEntity("USD", 1, "3.2405", "2026-11-20", 42),
                ExchangeRateEntity("RUB", 100, "3.481", "2026-11-20", 42),
            ),
            rates,
        )
    }

    @Test
    fun `a reply that is not a rate list is an error, not an empty update`() {
        assertThrows(IOException::class.java) { NbrbRates.parse("<html>502</html>", 0) }
        assertThrows(IOException::class.java) { NbrbRates.parse("[]", 0) }
    }
}
