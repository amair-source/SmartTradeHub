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
        val closes = candles.map { it.close }
        val rsiValues = rsi(closes, 14)
        val previousRsi = rsiValues[rsiValues.lastIndex - 1]
        val currentRsi = rsiValues.last()
        val current = candles.last()
        val vwap = rollingVwap(candles, params.vwapPeriod).last()
        val fastEma = ema(closes, params.emaFastPeriod).last()
        val slowEma = ema(closes, params.emaSlowPeriod).last()
        val recent = candles.takeLast(params.fibWindow)
        val swingHigh = recent.maxOf { it.high }
        val swingLow = recent.minOf { it.low }
        val fib618 = swingHigh - (swingHigh - swingLow) * 0.618
        val inFibZone = current.close >= swingLow && current.close <= fib618 * 1.02
        val buy = fastEma > slowEma && current.close > vwap && inFibZone && previousRsi <= 30.0 && currentRsi > 30.0
        val sell = fastEma < slowEma && current.close < vwap && current.close >= fib618 * 0.98 && current.close <= swingHigh && previousRsi >= 70.0 && currentRsi < 70.0
        if (!buy && !sell) return null
        val direction = if (buy) "BUY" else "SELL"
        val atrVal = atr(candles, 14).coerceAtLeast(current.close * 0.0005)
        val stop = if (buy) current.close - atrVal * params.stopAtrMultiplier else current.close + atrVal * params.stopAtrMultiplier
        val target = if (buy) current.close + atrVal * params.targetAtrMultiplier else current.close - atrVal * params.targetAtrMultiplier
        val confidence = min(1.0, 0.5 + min(0.25, abs(currentRsi - 50.0) / 100.0))
        return Signal(direction, current.close, stop, target, confidence, currentRsi)
    }
}

class BollingerReversionStrategy : TradingStrategy {
    override val id = "bollinger_reversion"
    override val label = "Bollinger Mean Reversion"

    override fun analyze(candles: List<Candle>, params: StrategyParams): Signal? {
        if (candles.size < 50) return null
        val closes = candles.map { it.close }
        val recent = closes.takeLast(20)
        val mean = recent.average()
        val variance = recent.sumOf { (it - mean) * (it - mean) } / recent.size
        val stdDev = sqrt(variance)
        if (stdDev <= 0.0) return null
        val current = candles.last().close
        val atrVal = atr(candles, 14).coerceAtLeast(current * 0.0005)
        val confidence = min(1.0, 0.5 + abs(current - mean) / (stdDev * 6.0))
        return when {
            current < mean - 2.0 * stdDev -> Signal("BUY", current, current - atrVal * params.stopAtrMultiplier, mean, confidence, rsi(closes, 14).last())
            current > mean + 2.0 * stdDev -> Signal("SELL", current, current + atrVal * params.stopAtrMultiplier, mean, confidence, rsi(closes, 14).last())
            else -> null
        }
    }
}

class BreakoutMomentumStrategy : TradingStrategy {
    override val id = "breakout_momentum"
    override val label = "Breakout Momentum"

    override fun analyze(candles: List<Candle>, params: StrategyParams): Signal? {
        if (candles.size < 30) return null
        val recent = candles.dropLast(1).takeLast(params.fibWindow)
        val high = recent.maxOf { it.high }
        val low = recent.minOf { it.low }
        val current = candles.last().close
        val atrVal = atr(candles, 14).coerceAtLeast(current * 0.0005)
        val avgVol = candles.takeLast(20).map { it.volume }.average().coerceAtLeast(1.0)
        val volBoost = if (candles.last().volume > avgVol * 1.2) 0.1 else 0.0
        return when {
            current > high + atrVal * 0.2 -> Signal("BUY", current, current - atrVal * params.stopAtrMultiplier, current + atrVal * params.targetAtrMultiplier, min(1.0, 0.55 + volBoost), rsi(candles.map { it.close }, 14).last())
            current < low - atrVal * 0.2 -> Signal("SELL", current, current + atrVal * params.stopAtrMultiplier, current - atrVal * params.targetAtrMultiplier, min(1.0, 0.55 + volBoost), rsi(candles.map { it.close }, 14).last())
            else -> null
        }
    }
}

class RsiExtremeStrategy : TradingStrategy {
    override val id = "rsi_extreme"
    override val label = "RSI Extreme Reversal"

    override fun analyze(candles: List<Candle>, params: StrategyParams): Signal? {
        if (candles.size < 40) return null
        val closes = candles.map { it.close }
        val rsiValues = rsi(closes, 14)
        val prev = rsiValues[rsiValues.lastIndex - 1]
        val curr = rsiValues.last()
        val current = candles.last().close
        val atrVal = atr(candles, 14).coerceAtLeast(current * 0.0005)
        return when {
            prev <= 25.0 && curr > prev -> Signal("BUY", current, current - atrVal * params.stopAtrMultiplier, current + atrVal * params.targetAtrMultiplier, 0.65, curr)
            prev >= 75.0 && curr < prev -> Signal("SELL", current, current + atrVal * params.stopAtrMultiplier, current - atrVal * params.targetAtrMultiplier, 0.65, curr)
            else -> null
        }
    }
}

private fun ema(values: List<Double>, period: Int): List<Double> {
    val output = MutableList(values.size) { values.first() }
    val alpha = 2.0 / (period + 1)
    for (i in 1 until values.size) output[i] = values[i] * alpha + output[i - 1] * (1 - alpha)
    return output
}

private fun rsi(values: List<Double>, period: Int): List<Double> {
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
    if (volume <= 0.0) {
        window.map { (it.high + it.low + it.close) / 3.0 }.average()
    } else {
        window.sumOf { ((it.high + it.low + it.close) / 3.0) * it.volume } / volume
    }
}

private fun atr(candles: List<Candle>, period: Int): Double {
    val start = max(1, candles.size - period)
    val ranges = (start until candles.size).map { i ->
        val previous = candles[i - 1].close
        max(candles[i].high - candles[i].low, max(abs(candles[i].high - previous), abs(candles[i].low - previous)))
    }
    return ranges.average()
}
