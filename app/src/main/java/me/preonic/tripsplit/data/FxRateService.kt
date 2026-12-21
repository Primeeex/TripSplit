package me.preonic.tripsplit.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class FxQuoteResult(
    /** Maps currency code -> units of that currency equal to 1 unit of [baseCurrency]. */
    val unitsPerBase: Map<String, Double>,
    val isLive: Boolean,
    val asOfDate: String?
)

class FxRateService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()
) {
    private val cache = mutableMapOf<String, FxQuoteResult>()

    suspend fun fetchRatesForBase(baseCurrency: String, forceRefresh: Boolean = false): FxQuoteResult {
        val base = baseCurrency.uppercase()
        if (!forceRefresh) {
            cache[base]?.let { return it }
        }
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("https://api.frankfurter.app/latest?from=$base")
                    .header("Accept", "application/json")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext fallbackQuotes(base)
                    }
                    val body = response.body?.string() ?: return@withContext fallbackQuotes(base)
                    val json = JSONObject(body)
                    val ratesJson = json.optJSONObject("rates") ?: return@withContext fallbackQuotes(base)
                    val date = json.optString("date", "").ifBlank { null }

                    val map = mutableMapOf<String, Double>(base to 1.0)
                    val keys = ratesJson.keys()
                    while (keys.hasNext()) {
                        val code = keys.next().uppercase()
                        val value = ratesJson.optDouble(code, Double.NaN)
                        if (!value.isNaN() && value > 0.0) {
                            map[code] = value
                        }
                    }
                    // Ensure all supported currencies have at least a fallback value
                    for (c in CurrencyCatalog.all) {
                        if (!map.containsKey(c.code)) {
                            map[c.code] = CurrencyCatalog.fallbackRate(base, c.code)
                        }
                    }
                    val result = FxQuoteResult(unitsPerBase = map, isLive = true, asOfDate = date)
                    cache[base] = result
                    result
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fallbackQuotes(base)
            }
        }
    }

    /** Returns multiplier: 1 unit of [fromCurrency] = X units of [baseCurrency]. */
    fun rateToBase(fromCurrency: String, baseCurrency: String, quotes: FxQuoteResult?): Double {
        val from = fromCurrency.uppercase()
        val base = baseCurrency.uppercase()
        if (from == base) return 1.0
        val unitsOfFromPerBase = quotes?.unitsPerBase?.get(from)
        return if (unitsOfFromPerBase != null && unitsOfFromPerBase > 0.0) {
            1.0 / unitsOfFromPerBase
        } else {
            CurrencyCatalog.fallbackRate(from, base)
        }
    }

    private fun fallbackQuotes(base: String): FxQuoteResult {
        val map = CurrencyCatalog.all.associate { info ->
            info.code to CurrencyCatalog.fallbackRate(base, info.code)
        }
        return FxQuoteResult(unitsPerBase = map, isLive = false, asOfDate = null)
    }
}
