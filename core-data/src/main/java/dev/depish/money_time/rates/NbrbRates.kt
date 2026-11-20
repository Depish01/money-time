package dev.depish.money_time.rates

import dev.depish.money_time.format.Currencies
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONException

/**
 * Official daily rates of the National Bank of the Republic of Belarus: free, no API key, and
 * quoted against BYN, which is exactly the base currency of the app.
 *
 * Plain [HttpURLConnection] and the platform's org.json: one GET a few times a day does not
 * justify an HTTP library.
 */
object NbrbRates {

    private const val DAILY_RATES_URL = "https://api.nbrb.by/exrates/rates?periodicity=0"
    private const val TIMEOUT_MS = 15_000

    /** Blocking; call from a background dispatcher. Throws [IOException] when offline or on a bad reply. */
    fun fetch(now: Long = System.currentTimeMillis()): List<ExchangeRateEntity> {
        val connection = URL(DAILY_RATES_URL).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("NBRB answered ${connection.responseCode}")
            }
            val body = connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            return parse(body, now)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Picks the currencies the app supports out of the bank's daily list:
     * `[{"Cur_Abbreviation":"USD","Cur_Scale":1,"Cur_OfficialRate":3.2405,"Date":"2026-11-20T00:00:00"}, …]`
     */
    fun parse(json: String, fetchedAt: Long): List<ExchangeRateEntity> {
        val array = try {
            JSONArray(json)
        } catch (e: JSONException) {
            throw IOException("NBRB reply is not a rate list", e)
        }
        val rates = (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val code = item.optString("Cur_Abbreviation")
            if (code == Currencies.BASE || !Currencies.isSupported(code)) return@mapNotNull null
            val scale = item.optInt("Cur_Scale", 0)
            val rate = item.optDouble("Cur_OfficialRate", Double.NaN)
            if (scale <= 0 || rate.isNaN() || rate <= 0.0) return@mapNotNull null
            ExchangeRateEntity(
                currency = code,
                scale = scale,
                // valueOf takes the shortest decimal form of the double: 3.2405, not 3.24049999…
                rate = BigDecimal.valueOf(rate).toPlainString(),
                date = item.optString("Date").take(10),
                fetchedAt = fetchedAt,
            )
        }
        if (rates.isEmpty()) throw IOException("NBRB reply has none of the supported currencies")
        return rates
    }
}
