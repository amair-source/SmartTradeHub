package com.smarttradehub.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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

    fun fetch(asset: Asset, apiKey: String): Pair<List<Candle>, String> {
        return when (asset.source) {
            "BINANCE" -> fetchBinance(asset.binanceSymbol)
            else -> fetchTwelveData(asset.tdSymbol, apiKey)
        }
    }

    internal fun binanceKlinesUrl(symbol: String): URL =
        URL("https://api.binance.com/api/v3/klines?symbol=$symbol&interval=$BINANCE_INTERVAL&limit=$CANDLE_LIMIT")

    internal fun twelveDataUrl(symbol: String, apiKey: String): URL {
        val encoded = URLEncoder.encode(symbol, "UTF-8")
        return URL("https://api.twelvedata.com/time_series?symbol=$encoded&interval=$TWELVEDATA_INTERVAL&outputsize=$CANDLE_LIMIT&apikey=$apiKey")
    }

    private fun errorMessage(code: Int, body: String, provider: String): String {
        val detail = try {
            JSONObject(body).optString("message").ifBlank { body }
        } catch (_: Exception) {
            body
        }.trim().take(160)
        return if (detail.isBlank()) "HTTP $code" else "$provider HTTP $code: $detail"
    }

    private fun fetchBinance(symbol: String): Pair<List<Candle>, String> {
        val connection = binanceKlinesUrl(symbol).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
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

    private fun fetchTwelveData(symbol: String, apiKey: String): Pair<List<Candle>, String> {
        if (apiKey.isBlank()) return Pair(emptyList(), "Missing TwelveData API key")
        val connection = twelveDataUrl(symbol, apiKey).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.requestMethod = "GET"
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        if (code !in 200..299) {
            return Pair(emptyList(), errorMessage(code, body, "TwelveData"))
        }
        val json = JSONObject(body)
        if (json.optString("status") != "ok") {
            val msg = json.optString("message", "TwelveData error")
            return Pair(emptyList(), msg)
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
        if (candles.isEmpty()) return Pair(emptyList(), "No valid candles returned")
        return Pair(candles, "OK")
    }
}
