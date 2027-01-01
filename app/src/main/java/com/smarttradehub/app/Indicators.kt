package com.smarttradehub.app

import kotlin.math.abs
import kotlin.math.max

/** Shared technical indicator math used by both the scanner strategies and the snapshot builder. */
object Indicators {
    fun ema(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        require(period >= 1) { "period must be >= 1" }
        val output = MutableList(values.size) { values.first() }
        val alpha = 2.0 / (period + 1)
        for (i in 1 until values.size) output[i] = values[i] * alpha + output[i - 1] * (1 - alpha)
        return output
    }

    fun rsi(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        require(period >= 1) { "period must be >= 1" }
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

    fun rollingVwap(candles: List<Candle>, period: Int): List<Double> = candles.indices.map { i ->
        val window = candles.subList(max(0, i - period + 1), i + 1)
        val volume = window.sumOf { it.volume }
        if (volume <= 0.0) {
            window.map { (it.high + it.low + it.close) / 3.0 }.average()
        } else {
            window.sumOf { ((it.high + it.low + it.close) / 3.0) * it.volume } / volume
        }
    }

    fun atr(candles: List<Candle>, period: Int): Double {
        if (candles.size < 2) return 0.0
        val start = max(1, candles.size - period)
        val ranges = (start until candles.size).map { i ->
            val previous = candles[i - 1].close
            max(candles[i].high - candles[i].low, max(abs(candles[i].high - previous), abs(candles[i].low - previous)))
        }
        return ranges.average()
    }
}
