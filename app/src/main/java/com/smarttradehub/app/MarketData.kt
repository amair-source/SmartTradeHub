package com.smarttradehub.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Candle(val high: Double, val low: Double, val close: Double, val volume: Double)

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
    fun fetch(asset: Asset, apiKey: String): Pair<List<Candle>, String> {
        return when (asset.source) {
            "BINANCE" -> fetchBinance(asset.binanceSymbol)
            else -> fetchTwelveData(asset.tdSymbol, apiKey)
        }
    }

    private fun fetchBinance(symbol: String): Pair<List<Candle>, String> {
        val url = URL("https://api.binance.com/api/v3/klines?symbol=$symbol&interval=1h&limit=100")
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.requestMethod = "GET"
        val code = connection.responseCode
        if (code != 200) {
            connection.disconnect()
            return Pair(emptyList(), "HTTP $code")
        }
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        val rows = JSONArray(body)
        val candles = (0 until rows.length()).map { index ->
            val row = rows.getJSONArray(index)
            Candle(row.getDouble(2), row.getDouble(3), row.getDouble(4), row.getDouble(5))
        }
        return Pair(candles, "OK")
    }

    private fun fetchTwelveData(symbol: String, apiKey: String): Pair<List<Candle>, String> {
        if (apiKey.isBlank()) return Pair(emptyList(), "Missing TwelveData API key")
        val encoded = URLEncoder.encode(symbol, "UTF-8")
        val url = URL("https://api.twelvedata.com/time_series?symbol=$encoded&interval=1h&outputsize=100&apikey=$apiKey")
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.requestMethod = "GET"
        val code = connection.responseCode
        if (code != 200) {
            connection.disconnect()
            return Pair(emptyList(), "HTTP $code")
        }
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        val json = JSONObject(body)
        if (json.optString("status") != "ok") {
            val msg = json.optString("message", "TwelveData error")
            return Pair(emptyList(), msg)
        }
        val values = json.getJSONArray("values")
        val candles = ArrayList<Candle>(values.length())
        for (i in values.length() - 1 downTo 0) {
            val row = values.getJSONObject(i)
            candles.add(
                Candle(
                    row.optString("high").toDoubleOrNull() ?: 0.0,
                    row.optString("low").toDoubleOrNull() ?: 0.0,
                    row.optString("close").toDoubleOrNull() ?: 0.0,
                    row.optString("volume").toDoubleOrNull() ?: 0.0
                )
            )
        }
        return Pair(candles, "OK")
    }
}
