package com.smarttradehub.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object BtcAnalyzer {
    /** Convenience wrapper used by tests and one-off analysis: Fib/VWAP/EMA confluence on any candles. */
    fun analyze(
        candles: List<Candle>,
        fibWindow: Int = 40,
        vwapPeriod: Int = 24,
        emaFastPeriod: Int = 8,
        emaSlowPeriod: Int = 21,
        stopAtrMultiplier: Double = 1.5,
        targetAtrMultiplier: Double = 3.0
    ): Signal? {
        val params = StrategyParams(fibWindow, vwapPeriod, emaFastPeriod, emaSlowPeriod, stopAtrMultiplier, targetAtrMultiplier)
        return FibVwapEmaStrategy().analyze(candles, params)
    }

    /**
     * Computes the indicator snapshot for the dashboard. [signal] and [strategyName] come from
     * the enabled strategies in [Strategies]; they are stored on the snapshot as-is so the
     * selected strategy is what the user sees and what gets saved.
     */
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
        if (candles.size < maxOf(60, emaSlowPeriod + 5) || fibWindow < 10) {
            val price = candles.lastOrNull()?.close ?: 0.0
            return MarketSnapshot(
                asset = asset, candles = candles, price = price, rsi = 50.0, vwap = price,
                emaFast = price, emaSlow = price, fib618 = price, swingHigh = price, swingLow = price,
                atr = 0.0, signal = signal, status = status, error = error,
                strategyName = strategyName.orEmpty()
            )
        }
        val closes = candles.map { it.close }
        val current = candles.last()
        val currentRsi = Indicators.rsi(closes, 14).last()
        val vwap = Indicators.rollingVwap(candles, vwapPeriod).last()
        val fastEma = Indicators.ema(closes, emaFastPeriod).last()
        val slowEma = Indicators.ema(closes, emaSlowPeriod).last()
        val recent = candles.takeLast(fibWindow)
        val swingHigh = recent.maxOf { it.high }
        val swingLow = recent.minOf { it.low }
        val fib618 = swingHigh - (swingHigh - swingLow) * 0.618
        val atrVal = Indicators.atr(candles, 14).coerceAtLeast(current.close * 0.0005)
        return MarketSnapshot(
            asset = asset,
            candles = candles,
            price = current.close,
            rsi = currentRsi,
            vwap = vwap,
            emaFast = fastEma,
            emaSlow = slowEma,
            fib618 = fib618,
            swingHigh = swingHigh,
            swingLow = swingLow,
            atr = atrVal,
            signal = signal,
            status = status,
            error = error,
            strategyName = strategyName.orEmpty()
        )
    }

    internal fun volumeConfidenceBonus(candles: List<Candle>): Double {
        val current = candles.lastOrNull() ?: return 0.0
        val avgVolume = candles.takeLast(20).map { it.volume }.average()
        if (avgVolume <= 0.0 || current.volume <= 0.0) return 0.0
        return min(0.25, max(0.0, current.volume / avgVolume - 1.0) / 4.0)
    }

    internal fun baseConfidence(rsi: Double): Double =
        min(1.0, 0.5 + min(0.25, abs(rsi - 50.0) / 100.0))
}
