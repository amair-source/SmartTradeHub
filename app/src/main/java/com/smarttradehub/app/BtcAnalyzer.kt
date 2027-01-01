package com.smarttradehub.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object BtcAnalyzer {
    fun analyze(
        candles: List<Candle>,
        fibWindow: Int = 40,
        vwapPeriod: Int = 24,
        emaFastPeriod: Int = 8,
        emaSlowPeriod: Int = 21,
        stopAtrMultiplier: Double = 1.5,
        targetAtrMultiplier: Double = 3.0
    ): Signal? = analyzeSnapshot(
        asset = Asset.BTCUSDT,
        candles = candles,
        fibWindow = fibWindow,
        vwapPeriod = vwapPeriod,
        emaFastPeriod = emaFastPeriod,
        emaSlowPeriod = emaSlowPeriod,
        stopAtrMultiplier = stopAtrMultiplier,
        targetAtrMultiplier = targetAtrMultiplier,
        status = "OK"
    ).signal

    fun analyzeSnapshot(
        asset: Asset,
        candles: List<Candle>,
        fibWindow: Int = 40,
        vwapPeriod: Int = 24,
        emaFastPeriod: Int = 8,
        emaSlowPeriod: Int = 21,
        stopAtrMultiplier: Double = 1.5,
        targetAtrMultiplier: Double = 3.0,
        status: String = "OK",
        error: String = ""
    ): MarketSnapshot {
        if (candles.size < maxOf(60, emaSlowPeriod + 5) || fibWindow < 10) {
            val price = candles.lastOrNull()?.close ?: 0.0
            return MarketSnapshot(asset, candles, price, 50.0, price, price, price, price, price, price, 0.0, null, status, error)
        }
        val closes = candles.map { it.close }
        val rsiValues = rsi(closes, 14)
        val previousRsi = rsiValues[rsiValues.lastIndex - 1]
        val currentRsi = rsiValues.last()
        val current = candles.last()
        val vwap = rollingVwap(candles, vwapPeriod).last()
        val fastEma = ema(closes, emaFastPeriod).last()
        val slowEma = ema(closes, emaSlowPeriod).last()
        val recent = candles.takeLast(fibWindow)
        val swingHigh = recent.maxOf { it.high }
        val swingLow = recent.minOf { it.low }
        val fib618 = swingHigh - (swingHigh - swingLow) * 0.618
        val atrVal = atr(candles, 14).coerceAtLeast(current.close * 0.0005)
        val inFibZone = current.close >= swingLow && current.close <= fib618 * 1.02
        val buy = fastEma > slowEma && current.close > vwap && inFibZone && previousRsi <= 30.0 && currentRsi > 30.0
        val sell = fastEma < slowEma && current.close < vwap && current.close >= fib618 * 0.98 && current.close <= swingHigh && previousRsi >= 70.0 && currentRsi < 70.0
        val signal = if (buy || sell) {
            val direction = if (buy) "BUY" else "SELL"
            val stop = if (buy) current.close - atrVal * stopAtrMultiplier else current.close + atrVal * stopAtrMultiplier
            val target = if (buy) current.close + atrVal * targetAtrMultiplier else current.close - atrVal * targetAtrMultiplier
            val avgVolume = candles.takeLast(20).map { it.volume }.average().coerceAtLeast(1.0)
            val volumeRatio = if (current.volume > 0.0) current.volume / avgVolume else 1.0
            val confidence = min(1.0, 0.5 + min(0.25, abs(currentRsi - 50.0) / 100.0) + min(0.25, max(0.0, volumeRatio - 1.0) / 4.0))
            Signal(direction, current.close, stop, target, confidence, currentRsi)
        } else null
        return MarketSnapshot(asset, candles, current.close, currentRsi, vwap, fastEma, slowEma, fib618, swingHigh, swingLow, atrVal, signal, status, error)
    }

    fun buildSnapshot(
        asset: Asset,
        candles: List<Candle>,
        signal: Signal?,
        strategyName: String?,
        fibWindow: Int = 40,
        vwapPeriod: Int = 24,
        emaFastPeriod: Int = 8,
        emaSlowPeriod: Int = 21,
        stopAtrMultiplier: Double = 1.5,
        targetAtrMultiplier: Double = 3.0,
        status: String = "OK",
        error: String = ""
    ): MarketSnapshot {
        val base = analyzeSnapshot(asset, candles, fibWindow, vwapPeriod, emaFastPeriod, emaSlowPeriod, stopAtrMultiplier, targetAtrMultiplier, status, error)
        return base.copy(strategyName = strategyName.orEmpty())
    }

    private fun ema(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val output = MutableList(values.size) { values.first() }
        val alpha = 2.0 / (period + 1)
        for (i in 1 until values.size) output[i] = values[i] * alpha + output[i - 1] * (1 - alpha)
        return output
    }

    private fun rsi(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val output = MutableList(values.size) { 50.0 }
        for (i in period until values.size) {
            var gain = 0.0
            var loss = 0.0
            for (j in i - period + 1..i) {
                val delta = values[j] - values[j - 1]
                if (delta >= 0) gain += delta else loss -= delta
            }
            val avgLoss = loss / period
            output[i] = if (avgLoss == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + (gain / period) / avgLoss)
        }
        return output
    }

    private fun rollingVwap(candles: List<Candle>, period: Int): List<Double> = candles.indices.map { i ->
        val window = candles.subList(max(0, i - period + 1), i + 1)
        val volume = window.sumOf { it.volume }
        if (volume <= 0.0) window.map { (it.high + it.low + it.close) / 3.0 }.average()
        else window.sumOf { ((it.high + it.low + it.close) / 3.0) * it.volume } / volume
    }

    private fun atr(candles: List<Candle>, period: Int): Double {
        if (candles.size < 2) return 0.0
        val start = max(1, candles.size - period)
        return (start until candles.size).map { i ->
            val previous = candles[i - 1].close
            max(candles[i].high - candles[i].low, max(abs(candles[i].high - previous), abs(candles[i].low - previous)))
        }.average()
    }
}
