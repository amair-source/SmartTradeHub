package com.smarttradehub.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class Candle(
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val openTime: Long = 0L
)

data class Signal(
    val direction: String,
    val entry: Double,
    val stopLoss: Double,
    val takeProfit: Double,
    val confidence: Double,
    val rsi: Double
)

data class MarketSnapshot(
    val asset: Asset,
    val candles: List<Candle>,
    val price: Double,
    val rsi: Double,
    val vwap: Double,
    val emaFast: Double,
    val emaSlow: Double,
    val fib618: Double,
    val swingHigh: Double,
    val swingLow: Double,
    val atr: Double,
    val signal: Signal?,
    val status: String,
    val error: String = "",
    val strategyName: String = ""
)

object MarketClient {
    /** Binance uses "1m" for one-minute candles. */
    const val BINANCE_INTERVAL = "1m"
    /** TwelveData uses "1min" for one-minute candles; "1m" is rejected with HTTP 400. */
    const val TWELVEDATA_INTERVAL = "1min"
    const val CANDLE_LIMIT = 200

    private const val TIMEOUT_MS = 15_000
    private const val TWELVEDATA_CACHE_MS = 20_000L
    private const val DEFAULT_RATE_LIMIT_COOLDOWN_MS = 60_000L
    private const val MAX_RETRY_AFTER_WAIT_MS = 4_000L

    private data class CachedCandles(val fetchedAt: Long, val candles: List<Candle>)

    private data class TwelveDataAttempt(
        val candles: List<Candle> = emptyList(),
        val status: String,
        val httpCode: Int = 200,
        val retryAfterSeconds: Long? = null
    )

    /** Last successful TwelveData candles per asset; avoids burning quota on rapid re-scans. */
    private val twelveDataCache = ConcurrentHashMap<String, CachedCandles>()

    /** Per-key cooldown after a 429 so parallel/next requests don't keep hammering a limited key. */
    private val keyCooldownUntil = ConcurrentHashMap<String, Long>()

    fun fetch(asset: Asset, apiKey: String): Pair<List<Candle>, String> =
        fetch(asset, listOf(apiKey))

    fun fetch(asset: Asset, apiKeys: List<String>): Pair<List<Candle>, String> {
        return when (asset.source) {
            "BINANCE" -> fetchBinance(asset.binanceSymbol)
            else -> {
                val now = System.currentTimeMillis()
                val cached = twelveDataCache[asset.id]
                if (cached != null && now - cached.fetchedAt in 0L..TWELVEDATA_CACHE_MS) {
                    return Pair(cached.candles, "OK")
                }
                val result = fetchTwelveData(asset.tdSymbol, apiKeys)
                if (result.second == "OK") {
                    twelveDataCache[asset.id] = CachedCandles(System.currentTimeMillis(), result.first)
                }
                result
            }
        }
    }

    internal fun binanceKlinesUrl(symbol: String): URL =
        URL("https://api.binance.com/api/v3/klines?symbol=$symbol&interval=$BINANCE_INTERVAL&limit=$CANDLE_LIMIT")

    internal fun twelveDataUrl(symbol: String, apiKey: String): URL {
        val encodedSymbol = URLEncoder.encode(symbol, "UTF-8")
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        return URL("https://api.twelvedata.com/time_series?symbol=$encodedSymbol&interval=$TWELVEDATA_INTERVAL&outputsize=$CANDLE_LIMIT&apikey=$encodedKey")
    }

    internal fun parseRetryAfterSeconds(value: String?): Long? =
        value?.trim()?.toLongOrNull()?.takeIf { it > 0 }

    internal fun isTransientTwelveDataStatus(httpCode: Int): Boolean =
        httpCode == 429 || httpCode in 500..599

    private fun errorMessage(
        code: Int,
        body: String,
        provider: String,
        retryAfterSeconds: Long? = null
    ): String {
        val detail = try {
            JSONObject(body).optString("message").ifBlank { body }
        } catch (_: Exception) {
            body
        }.trim().take(160)
        val fallback = when (code) {
            400 -> "bad request (check symbol, interval and API key)"
            429 -> "rate limit reached (wait for quota reset or add more API keys)"
            else -> ""
        }
        val text = detail.ifBlank { fallback }
        val base = if (text.isBlank()) "$provider HTTP $code" else "$provider HTTP $code: $text"
        return if (code == 429 && retryAfterSeconds != null && !detail.contains("retry after", ignoreCase = true)) {
            "$base (retry after ${retryAfterSeconds}s)"
        } else {
            base
        }
    }

    private fun fetchBinance(symbol: String): Pair<List<Candle>, String> {
        val connection = binanceKlinesUrl(symbol).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.requestMethod = "GET"
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        if (code !in 200..299) {
            return Pair(emptyList(), errorMessage(code, body, "Binance"))
        }
        val rows = JSONArray(body)
        val candles = (0 until rows.length()).map { index ->
            val row = rows.getJSONArray(index)
            Candle(
                high = row.getDouble(2),
                low = row.getDouble(3),
                close = row.getDouble(4),
                volume = row.getDouble(5),
                openTime = row.optLong(0, 0L)
            )
        }
        if (candles.isEmpty()) return Pair(emptyList(), "Binance returned no candles")
        return Pair(candles, "OK")
    }

    /**
     * Tries every configured TwelveData key in order. 429/401/403/400/5xx on one key
     * falls through to the next key; 429 sets a per-key cooldown and short Retry-After
     * delays are retried once. Error text includes the provider/API message so 400
     * (bad parameter) and 429 (quota) are distinguishable in the UI.
     */
    private fun fetchTwelveData(symbol: String, rawKeys: List<String>): Pair<List<Candle>, String> {
        val keys = rawKeys.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (keys.isEmpty()) return Pair(emptyList(), "Missing TwelveData API key")

        val now = System.currentTimeMillis()
        val readyKeys = keys.filter { key -> (keyCooldownUntil[key] ?: 0L) <= now }
        if (readyKeys.isEmpty()) {
            val soonest = keys.minOf { keyCooldownUntil[it] ?: now }
            val waitSec = ((soonest - now + 999L) / 1000L).coerceAtLeast(1L)
            return Pair(
                emptyList(),
                "TwelveData HTTP 429: rate limit reached for all configured keys; retry in ${waitSec}s"
            )
        }

        var lastError = "TwelveData request failed"
        var retryKey: String? = null
        var retryWaitMs = 0L

        for (key in readyKeys) {
            val attempt = fetchTwelveDataOnce(symbol, key)
            if (attempt.status == "OK") {
                keyCooldownUntil.remove(key)
                return Pair(attempt.candles, "OK")
            }
            lastError = attempt.status
            if (attempt.httpCode == 429) {
                val waitMs = ((attempt.retryAfterSeconds ?: DEFAULT_RATE_LIMIT_COOLDOWN_MS / 1000L) * 1000L)
                    .coerceAtLeast(1000L)
                keyCooldownUntil[key] = System.currentTimeMillis() + waitMs
                val retrySec = attempt.retryAfterSeconds
                if (retrySec != null && retrySec * 1000L <= MAX_RETRY_AFTER_WAIT_MS) {
                    retryKey = key
                    retryWaitMs = retrySec * 1000L
                }
            } else if (isTransientTwelveDataStatus(attempt.httpCode)) {
                retryKey = key
                retryWaitMs = 0L
            }
        }

        val keyToRetry = retryKey
        if (keyToRetry != null) {
            if (retryWaitMs > 0) {
                try {
                    Thread.sleep(retryWaitMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            val attempt = fetchTwelveDataOnce(symbol, keyToRetry)
            if (attempt.status == "OK") {
                keyCooldownUntil.remove(keyToRetry)
                return Pair(attempt.candles, "OK")
            }
            lastError = attempt.status
            if (attempt.httpCode == 429) {
                val waitMs = ((attempt.retryAfterSeconds ?: DEFAULT_RATE_LIMIT_COOLDOWN_MS / 1000L) * 1000L)
                    .coerceAtLeast(1000L)
                keyCooldownUntil[keyToRetry] = System.currentTimeMillis() + waitMs
            }
        }

        if (readyKeys.size > 1) lastError = "$lastError (tried ${readyKeys.size} keys)"
        return Pair(emptyList(), lastError)
    }

    private fun fetchTwelveDataOnce(symbol: String, apiKey: String): TwelveDataAttempt {
        val connection = twelveDataUrl(symbol, apiKey).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.requestMethod = "GET"
        val code = connection.responseCode
        val retryAfter = parseRetryAfterSeconds(connection.getHeaderField("Retry-After"))
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        if (code !in 200..299) {
            return TwelveDataAttempt(
                status = errorMessage(code, body, "TwelveData", retryAfter),
                httpCode = code,
                retryAfterSeconds = retryAfter
            )
        }
        val json = try {
            JSONObject(body)
        } catch (e: Exception) {
            return TwelveDataAttempt(
                status = "TwelveData invalid response: ${e.message ?: e.javaClass.simpleName}",
                httpCode = code
            )
        }
        if (json.optString("status") != "ok") {
            val apiCode = json.optInt("code", 0).takeIf { it > 0 } ?: code
            val msg = json.optString("message", "").trim().take(160).ifBlank { "TwelveData error" }
            return TwelveDataAttempt(
                status = "TwelveData HTTP $apiCode: $msg",
                httpCode = apiCode,
                retryAfterSeconds = if (apiCode == 429) retryAfter else null
            )
        }
        val values = json.getJSONArray("values")
        val candles = ArrayList<Candle>(values.length())
        for (i in values.length() - 1 downTo 0) {
            val row = values.getJSONObject(i)
            val high = row.optString("high").toDoubleOrNull() ?: continue
            val low = row.optString("low").toDoubleOrNull() ?: continue
            val close = row.optString("close").toDoubleOrNull() ?: continue
            if (high <= 0.0 || low <= 0.0 || close <= 0.0) continue
            candles.add(
                Candle(
                    high = high,
                    low = low,
                    close = close,
                    volume = row.optString("volume").toDoubleOrNull() ?: 0.0
                )
            )
        }
        if (candles.isEmpty()) return TwelveDataAttempt(status = "No valid candles returned", httpCode = code)
        return TwelveDataAttempt(candles = candles, status = "OK")
    }
}
