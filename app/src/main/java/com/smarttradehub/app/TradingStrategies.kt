package com.smarttradehub.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

interface TradingStrategy {
    val id: String
    val label: String
    fun analyze(candles: List<Candle>, params: StrategyParams): Signal?
}

data class StrategyParams(
    val fibWindow: Int = 40,
    val vwapPeriod: Int = 24,
    val emaFastPeriod: Int = 8,
    val emaSlowPeriod: Int = 21,
    val stopAtrMultiplier: Double = 1.5,
    val targetAtrMultiplier: Double = 3.0
)

object Strategies {
    val all: List<TradingStrategy> = listOf(
        FibVwapEmaStrategy(),
        BollingerReversionStrategy(),
        BreakoutMomentumStrategy(),
        RsiExtremeStrategy()
    )

    fun byId(id: String): TradingStrategy? = all.find { it.id == id }

    /**
     * Runs every enabled strategy in fixed priority order and returns the first signal
     * together with the label of the strategy that produced it. A strategy that is not
     * enabled is never evaluated, so it can never produce a signal.
     */
    fun analyzeAll(
        candles: List<Candle>,
        enabledIds: Set<String>,
        params: StrategyParams
    ): Pair<Signal?, String?> {
        for (strategy in all) {
            if (strategy.id !in enabledIds) continue
            val sig = strategy.analyze(candles, params)
            if (sig != null) return sig to strategy.label
        }
        return null to null
    }
}

class FibVwapEmaStrategy : TradingStrategy {
    override val id = "fib_vwap_ema"
    override val label = "Fib/VWAP/EMA Confluence"

    override fun analyze(candles: List<Candle>, params: StrategyParams): Signal? {
        if (candles.size < maxOf(60, params.emaSlowPeriod + 5) || params.fibWindow < 10) return null
        val current = candles.last()
        if (current.close <= 0.0) return null
        val closes = candles.map { it.close }
        val rsiValues = Indicators.rsi(closes, 14)
        val previousRsi = rsiValues[rsiValues.lastIndex - 1]
        val currentRsi = rsiValues.last()
        val vwap = Indicators.rollingVwap(candles, params.vwapPeriod).last()
        val fastEma = Indicators.ema(closes, params.emaFastPeriod).last()
        val slowEma = Indicators.ema(closes, params.emaSlowPeriod).last()
        val recent = candles.takeLast(params.fibWindow)
        val swingHigh = recent.maxOf { it.high }
        val swingLow = recent.minOf { it.low }
        val fib618 = swingHigh - (swingHigh - swingLow) * 0.618
        val inFibZone = current.close >= swingLow && current.close <= fib618 * 1.02
        val buy = fastEma > slowEma && current.close > vwap && inFibZone && previousRsi <= 30.0 && currentRsi > 30.0
        val sell = fastEma < slowEma && current.close < vwap && current.close >= fib618 * 0.98 && current.close <= swingHigh && previousRsi >= 70.0 && currentRsi < 70.0
        if (!buy && !sell) return null
        val direction = if (buy) "BUY" else "SELL"
        val atrVal = Indicators.atr(candles, 14).coerceAtLeast(current.close * 0.0005)
        val stop = if (buy) current.close - atrVal * params.stopAtrMultiplier else current.close + atrVal * params.stopAtrMultiplier
        val target = if (buy) current.close + atrVal * params.targetAtrMultiplier else current.close - atrVal * params.targetAtrMultiplier
        val confidence = min(1.0, BtcAnalyzer.baseConfidence(currentRsi) + BtcAnalyzer.volumeConfidenceBonus(candles))
        return Signal(direction, current.close, stop, target, confidence, currentRsi)
    }
}

class BollingerReversionStrategy : TradingStrategy {
    override val id = "bollinger_reversion"
    override val label = "Bollinger Mean Reversion"

    override fun analyze(candles: List<Candle>, params: StrategyParams): Signal? {
        if (candles.size < 50) return null
        val closes = candles.map { it.close }
        val current = candles.last().close
        if (current <= 0.0) return null
        val recent = closes.takeLast(20)
        val mean = recent.average()
        val variance = recent.sumOf { (it - mean) * (it - mean) } / recent.size
        val stdDev = sqrt(variance)
        if (stdDev <= 0.0) return null
        val atrVal = Indicators.atr(candles, 14).coerceAtLeast(current * 0.0005)
        val stopMultiplier = params.stopAtrMultiplier
        val targetMultiplier = params.targetAtrMultiplier
        val confidence = min(1.0, 0.5 + abs(current - mean) / (stdDev * 6.0))
        val rsiNow = Indicators.rsi(closes, 14).last()
        return when {
            current < mean - 2.0 * stdDev -> Signal(
                "BUY", current,
                current - atrVal * stopMultiplier,
                current + atrVal * targetMultiplier,
                confidence, rsiNow
            )
            current > mean + 2.0 * stdDev -> Signal(
                "SELL", current,
                current + atrVal * stopMultiplier,
                current - atrVal * targetMultiplier,
                confidence, rsiNow
            )
            else -> null
        }
    }
}

class BreakoutMomentumStrategy : TradingStrategy {
    override val id = "breakout_momentum"
    override val label = "Breakout Momentum"

    override fun analyze(candles: List<Candle>, params: StrategyParams): Signal? {
        if (candles.size < 30) return null
        val current = candles.last().close
        if (current <= 0.0) return null
        val recent = candles.dropLast(1).takeLast(params.fibWindow.coerceAtLeast(1))
        if (recent.isEmpty()) return null
        val high = recent.maxOf { it.high }
        val low = recent.minOf { it.low }
        val atrVal = Indicators.atr(candles, 14).coerceAtLeast(current * 0.0005)
        val avgVol = candles.takeLast(20).map { it.volume }.average()
        val volBoost = if (avgVol > 0.0 && candles.last().volume > avgVol * 1.2) 0.1 else 0.0
        val rsiNow = Indicators.rsi(candles.map { it.close }, 14).last()
        return when {
            current > high + atrVal * 0.2 -> Signal(
                "BUY", current,
                current - atrVal * params.stopAtrMultiplier,
                current + atrVal * params.targetAtrMultiplier,
                min(1.0, 0.55 + volBoost), rsiNow
            )
            current < low - atrVal * 0.2 -> Signal(
                "SELL", current,
                current + atrVal * params.stopAtrMultiplier,
                current - atrVal * params.targetAtrMultiplier,
                min(1.0, 0.55 + volBoost), rsiNow
            )
            else -> null
        }
    }
}

class RsiExtremeStrategy : TradingStrategy {
    override val id = "rsi_extreme"
    override val label = "RSI Extreme Reversal"

    override fun analyze(candles: List<Candle>, params: StrategyParams): Signal? {
        if (candles.size < 40) return null
        val current = candles.last().close
        if (current <= 0.0) return null
        val closes = candles.map { it.close }
        val rsiValues = Indicators.rsi(closes, 14)
        val prev = rsiValues[rsiValues.lastIndex - 1]
        val curr = rsiValues.last()
        val atrVal = Indicators.atr(candles, 14).coerceAtLeast(current * 0.0005)
        return when {
            prev <= 25.0 && curr > prev -> Signal(
                "BUY", current,
                current - atrVal * params.stopAtrMultiplier,
                current + atrVal * params.targetAtrMultiplier,
                0.65, curr
            )
            prev >= 75.0 && curr < prev -> Signal(
                "SELL", current,
                current + atrVal * params.stopAtrMultiplier,
                current - atrVal * params.targetAtrMultiplier,
                0.65, curr
            )
            else -> null
        }
    }
}
