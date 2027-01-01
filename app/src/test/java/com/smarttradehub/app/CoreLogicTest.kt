package com.smarttradehub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    /** 99 bars of a steady decline followed by one strong bullish candle that crosses RSI back above 30. */
    private fun fibBuyCandles(): List<Candle> {
        val candles = ArrayList<Candle>(100)
        for (i in 0 until 99) {
            val close = 1000.0 - i * 0.5
            candles.add(Candle(high = close + 0.8, low = close - 0.8, close = close, volume = 100.0, openTime = i * 60_000L))
        }
        val prev = candles.last().close
        val close = prev + 25.0
        candles.add(Candle(high = close + 0.5, low = prev - 0.2, close = close, volume = 250.0, openTime = 99 * 60_000L))
        return candles
    }

    @Test fun emaOfConstantSeriesIsConstant() {
        val values = List(30) { 42.0 }
        val ema = Indicators.ema(values, 8)
        assertEquals(30, ema.size)
        ema.forEach { assertEquals(42.0, it, 1e-9) }
    }

    @Test fun rsiStartsWithFiftyAndStaysInRange() {
        val values = listOf(1.0, 2.0, 3.0, 2.5, 4.0, 3.0, 5.0, 6.0, 4.0, 7.0, 8.0, 9.0, 5.0, 6.0, 10.0, 11.0, 9.0)
        val rsi = Indicators.rsi(values, 14)
        assertEquals(50.0, rsi.first(), 1e-9)
        rsi.forEach { assertTrue(it in 0.0..100.0) }
    }

    @Test fun rsiIsHundredWhenAllGains() {
        val values = List(20) { it.toDouble() }
        val rsi = Indicators.rsi(values, 14)
        assertEquals(100.0, rsi.last(), 1e-9)
    }

    @Test fun vwapFallsBackToTypicalPriceAverageWithoutVolume() {
        val candles = listOf(
            Candle(high = 12.0, low = 6.0, close = 9.0, volume = 0.0),
            Candle(high = 15.0, low = 9.0, close = 12.0, volume = 0.0)
        )
        val vwap = Indicators.rollingVwap(candles, 24).last()
        assertEquals(10.5, vwap, 1e-9)
    }

    @Test fun vwapWeightsByVolume() {
        val candles = listOf(
            Candle(high = 10.0, low = 10.0, close = 10.0, volume = 1.0),
            Candle(high = 20.0, low = 20.0, close = 20.0, volume = 3.0)
        )
        val vwap = Indicators.rollingVwap(candles, 24).last()
        assertEquals(17.5, vwap, 1e-9)
    }

    @Test fun fibStrategyProducesBuySignalOnEngineeredCross() {
        val params = StrategyParams()
        val signal = FibVwapEmaStrategy().analyze(fibBuyCandles(), params)
        assertNotNull(signal)
        assertEquals("BUY", signal!!.direction)
        val entry = signal.entry
        assertTrue(signal.stopLoss < entry)
        assertTrue(signal.takeProfit > entry)
        assertTrue(signal.confidence in 0.0..1.0)
        // Default SL 1.5x ATR and TP 3.0x ATR -> reward:risk is 2:1.
        assertEquals(2.0, (signal.takeProfit - entry) / (entry - signal.stopLoss), 1e-6)
    }

    @Test fun analyzeAllOnlyUsesEnabledStrategies() {
        val candles = fibBuyCandles()
        val params = StrategyParams()
        val (noneSignal, noneName) = Strategies.analyzeAll(candles, emptySet(), params)
        assertNull(noneSignal)
        assertNull(noneName)

        val (fibSignal, fibName) = Strategies.analyzeAll(candles, setOf("fib_vwap_ema"), params)
        assertNotNull(fibSignal)
        assertEquals("Fib/VWAP/EMA Confluence", fibName)

        // With fib disabled, the RSI reversal strategy is the one allowed to fire.
        val (rsiSignal, rsiName) = Strategies.analyzeAll(candles, setOf("rsi_extreme"), params)
        assertNotNull(rsiSignal)
        assertEquals("RSI Extreme Reversal", rsiName)
    }

    @Test fun buildSnapshotKeepsStrategySignalInsteadOfRecomputingItsOwn() {
        val candles = fibBuyCandles()
        val strategySignal = Signal("SELL", 100.0, 105.0, 90.0, 0.9, 71.0)
        val snapshot = BtcAnalyzer.buildSnapshot(
            asset = Asset.BTCUSDT,
            candles = candles,
            signal = strategySignal,
            strategyName = "Bollinger Mean Reversion"
        )
        assertEquals(strategySignal, snapshot.signal)
        assertEquals("Bollinger Mean Reversion", snapshot.strategyName)
        assertTrue(snapshot.price > 0.0)
        assertTrue(snapshot.vwap > 0.0)
        assertTrue(snapshot.atr > 0.0)

        val noSignal = BtcAnalyzer.buildSnapshot(Asset.BTCUSDT, candles, null, null)
        assertNull(noSignal.signal)
    }

    @Test fun buildSnapshotHandlesShortCandleLists() {
        val candles = List(5) { Candle(10.0, 9.0, 9.5, 1.0) }
        val snapshot = BtcAnalyzer.buildSnapshot(Asset.BTCUSDT, candles, null, null)
        assertEquals(9.5, snapshot.price, 1e-9)
        assertNull(snapshot.signal)
    }

    @Test fun parseSetupAcceptsValidBuyAndSell() {
        val buy = AiChatClient.parseSetup("[SETUP: BTCUSDT|BUY|60000|59000|62000]", "Gemini", 123L)
        assertNotNull(buy)
        assertEquals(Asset.BTCUSDT.id, buy!!.assetId)
        assertEquals("BUY", buy.direction)
        assertEquals(60000.0, buy.entry, 1e-9)
        assertEquals(59000.0, buy.stopLoss, 1e-9)
        assertEquals(62000.0, buy.takeProfit, 1e-9)
        assertEquals("CHATBOT", buy.source)
        assertEquals(123L, buy.timestamp)

        val gold = AiChatClient.parseSetup("[SETUP: XAU/USD|SELL|2,300.50|2,320.00|2,250.00]", "Groq")
        assertNotNull(gold)
        assertEquals(Asset.XAUUSD.id, gold!!.assetId)
        assertEquals("SELL", gold.direction)
        assertEquals(2300.5, gold.entry, 1e-9)
    }

    @Test fun parseSetupRejectsInvalidSetups() {
        assertNull(AiChatClient.parseSetup("no setup line here", "Gemini"))
        assertNull(AiChatClient.parseSetup("[SETUP: DOGEUSDT|BUY|1|0.9|1.1]", "Gemini"))
        // Stop above entry on a BUY is invalid.
        assertNull(AiChatClient.parseSetup("[SETUP: BTCUSDT|BUY|60000|61000|62000]", "Gemini"))
        // Take profit below entry on a SELL is invalid.
        assertNull(AiChatClient.parseSetup("[SETUP: BTCUSDT|SELL|60000|61000|62000]", "Gemini"))
        assertNull(AiChatClient.parseSetup("[SETUP: BTCUSDT|BUY|0|0|0]", "Gemini"))
    }

    @Test fun assetLookupFallsBackToBtc() {
        assertEquals(Asset.EURUSD, Asset.find("EURUSD"))
        assertNull(Asset.find("UNKNOWN"))
        assertEquals(Asset.BTCUSDT, Asset.byId("UNKNOWN"))
        assertFalse(Asset.entries.isEmpty())
    }

    @Test fun marketUrlsUseCorrectOneMinuteIntervals() {
        val binance = MarketClient.binanceKlinesUrl("BTCUSDT").toString()
        assertTrue(binance.contains("interval=1m&"))
        assertTrue(binance.contains("limit=200"))
        assertFalse(binance.contains("interval=1min"))

        val twelve = MarketClient.twelveDataUrl("XAU/USD", "testkey").toString()
        assertTrue(twelve.contains("interval=1min&"))
        assertTrue(twelve.contains("outputsize=200"))
        assertTrue(twelve.contains("symbol=XAU%2FUSD"))
        assertTrue(twelve.contains("apikey=testkey"))
        // TwelveData rejects "1m" with HTTP 400.
        assertFalse(twelve.contains("interval=1m&"))
    }

    @Test fun twelveDataUrlEncodesApiKey() {
        val url = MarketClient.twelveDataUrl("EUR/USD", "key one&two").toString()
        assertTrue(url.contains("apikey=key+one%26two"))
        assertFalse(url.contains("apikey=key one&two"))
    }

    @Test fun retryAfterHeaderParsesPositiveSecondsOnly() {
        assertEquals(12L, MarketClient.parseRetryAfterSeconds("12"))
        assertEquals(3L, MarketClient.parseRetryAfterSeconds(" 3 "))
        assertNull(MarketClient.parseRetryAfterSeconds(null))
        assertNull(MarketClient.parseRetryAfterSeconds(""))
        assertNull(MarketClient.parseRetryAfterSeconds("0"))
        assertNull(MarketClient.parseRetryAfterSeconds("-5"))
        assertNull(MarketClient.parseRetryAfterSeconds("Wed, 21 Oct 2015 07:28:00 GMT"))
    }

    @Test fun goldUsesBinancePaxgProxyWithoutTwelveDataKey() {
        assertEquals("BINANCE", Asset.XAUUSD.source)
        assertEquals("PAXGUSDT", Asset.XAUUSD.binanceSymbol)
        assertEquals("", Asset.XAUUSD.tdSymbol)
        assertTrue(Asset.XAUUSD.label.contains("PAXG"))
        assertTrue(MarketClient.binanceKlinesUrl(Asset.XAUUSD.binanceSymbol).toString().contains("symbol=PAXGUSDT&"))
    }

    @Test fun transientTwelveDataStatusesAreRecognized() {
        assertTrue(MarketClient.isTransientTwelveDataStatus(429))
        assertTrue(MarketClient.isTransientTwelveDataStatus(500))
        assertTrue(MarketClient.isTransientTwelveDataStatus(503))
        assertFalse(MarketClient.isTransientTwelveDataStatus(400))
        assertFalse(MarketClient.isTransientTwelveDataStatus(401))
        assertFalse(MarketClient.isTransientTwelveDataStatus(403))
        assertFalse(MarketClient.isTransientTwelveDataStatus(200))
    }
}
