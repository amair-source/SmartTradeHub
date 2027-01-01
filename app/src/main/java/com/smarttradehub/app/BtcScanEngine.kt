package com.smarttradehub.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.util.Locale

data class AssetUiState(
    val asset: Asset,
    val price: String,
    val status: String,
    val error: String,
    val rsi: String,
    val vwap: String,
    val emaFast: String,
    val emaSlow: String,
    val fib618: String,
    val signal: String,
    val signalDetail: String,
    val lastScan: String
)

object BtcScanEngine {
    const val PREFS = "scanner"
    const val CHANNEL_SIGNALS = "btc_signals"
    private const val DEFAULT_DETAIL = "Monitoring Fib 61.8% + VWAP + EMA 8/21"

    fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Runs one full scan for [assets] and persists everything to SharedPreferences.
     * Synchronized so the foreground service, alarm receiver and WorkManager fallback
     * can never scan at the same time and double-insert/double-notify.
     */
    @Synchronized
    fun runOnce(context: Context, assets: List<Asset> = Asset.entries): Boolean {
        val app = context.applicationContext
        val prefs = prefs(app)
        val tdKeys = KeyStore.getTwelveDataKeyCandidates(app)
        val fibWindow = prefs.getInt("fib_window", 40)
        val vwapPeriod = prefs.getInt("vwap_period", 24)
        val emaFast = prefs.getInt("ema_fast", 8)
        val emaSlow = prefs.getInt("ema_slow", 21)
        val slAtr = prefs.getString("sl_atr", "1.5")?.toDoubleOrNull() ?: 1.5
        val tpAtr = prefs.getString("tp_atr", "3.0")?.toDoubleOrNull() ?: 3.0

        val enabledIds = prefs.getString("enabled_strategies", "fib_vwap_ema")!!
            .split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
        val params = StrategyParams(
            fibWindow = fibWindow,
            vwapPeriod = vwapPeriod,
            emaFastPeriod = emaFast,
            emaSlowPeriod = emaSlow,
            stopAtrMultiplier = slAtr,
            targetAtrMultiplier = tpAtr
        )

        val snapshots = runBlocking {
            assets.map { asset ->
                async(Dispatchers.IO) {
                    try {
                        val (candles, fetchStatus) = MarketClient.fetch(asset, tdKeys)
                        if (fetchStatus != "OK" || candles.isEmpty()) {
                            MarketSnapshot(
                                asset = asset,
                                candles = emptyList(),
                                price = 0.0,
                                rsi = 0.0,
                                vwap = 0.0,
                                emaFast = 0.0,
                                emaSlow = 0.0,
                                fib618 = 0.0,
                                swingHigh = 0.0,
                                swingLow = 0.0,
                                atr = 0.0,
                                signal = null,
                                status = if (fetchStatus.contains("Missing")) "NO KEY" else "ERROR",
                                error = fetchStatus
                            )
                        } else {
                            val (signal, strategyName) = Strategies.analyzeAll(candles, enabledIds, params)
                            BtcAnalyzer.buildSnapshot(
                                asset = asset,
                                candles = candles,
                                signal = signal,
                                strategyName = strategyName,
                                fibWindow = fibWindow,
                                vwapPeriod = vwapPeriod,
                                emaFastPeriod = emaFast,
                                emaSlowPeriod = emaSlow,
                                stopAtrMultiplier = slAtr,
                                targetAtrMultiplier = tpAtr,
                                status = "OK",
                                error = ""
                            )
                        }
                    } catch (e: Exception) {
                        MarketSnapshot(
                            asset = asset,
                            candles = emptyList(),
                            price = 0.0,
                            rsi = 0.0,
                            vwap = 0.0,
                            emaFast = 0.0,
                            emaSlow = 0.0,
                            fib618 = 0.0,
                            swingHigh = 0.0,
                            swingLow = 0.0,
                            atr = 0.0,
                            signal = null,
                            status = "ERROR",
                            error = e.message ?: e.javaClass.simpleName
                        )
                    }
                }
            }.awaitAll()
        }

        val now = System.currentTimeMillis()
        val nowText = now.toString()
        val editor = prefs.edit().putString("lastScan", nowText)
        val historyStore = TradeHistoryStore(app)
        var anyOk = false

        for (snap in snapshots) {
            val prefix = "asset_${snap.asset.id}_"
            if (snap.status == "OK" && snap.price > 0.0) {
                anyOk = true
                val priceStr = fmt(snap.price, snap.asset.priceDecimals)
                editor.putString("${prefix}price", priceStr)
                editor.putString("${prefix}status", "OK")
                editor.putString("${prefix}error", "")
                editor.putString("${prefix}rsi", String.format(Locale.US, "%.1f", snap.rsi))
                editor.putString("${prefix}vwap", fmt(snap.vwap, snap.asset.priceDecimals))
                editor.putString("${prefix}ema_fast", fmt(snap.emaFast, snap.asset.priceDecimals))
                editor.putString("${prefix}ema_slow", fmt(snap.emaSlow, snap.asset.priceDecimals))
                editor.putString("${prefix}fib618", fmt(snap.fib618, snap.asset.priceDecimals))
                editor.putString("${prefix}scan_time", nowText)

                if (snap.asset == Asset.BTCUSDT) {
                    editor.putString("lastPrice", priceStr)
                    editor.putString("lastStatus", "OK")
                    editor.putString("lastError", "")
                }

                val sig = snap.signal
                if (sig != null) {
                    val strategyLabel = snap.strategyName.ifBlank { "Selected strategy" }
                    val detail = "$strategyLabel\nEntry ${fmt(sig.entry, snap.asset.priceDecimals)}  •  SL ${fmt(sig.stopLoss, snap.asset.priceDecimals)}  •  TP ${fmt(sig.takeProfit, snap.asset.priceDecimals)}\nConf ${(sig.confidence * 100).toInt()}%  •  RSI ${String.format(Locale.US, "%.1f", sig.rsi)}  •  Fixed SL/TP"
                    // One alert per asset/direction per 1m candle so repeated scans of the
                    // same live candle don't spam notifications or duplicate history rows.
                    val candleBucket = (snap.candles.lastOrNull()?.openTime?.takeIf { it > 0L } ?: now) / 60_000L
                    val dedupeKey = "${snap.asset.id}:${sig.direction}:$candleBucket"

                    editor.putString("${prefix}signal", sig.direction)
                    editor.putString("${prefix}detail", detail)
                    if (snap.asset == Asset.BTCUSDT) {
                        editor.putString("lastSignal", sig.direction)
                        editor.putString("lastSignalDetail", detail)
                    }

                    val lastAlert = prefs.getString("${prefix}last_alert", "") ?: ""
                    if (dedupeKey != lastAlert) {
                        editor.putString("${prefix}last_alert", dedupeKey)
                        historyStore.insert(
                            TradeRecord(
                                timestamp = now,
                                assetId = snap.asset.id,
                                assetLabel = snap.asset.label,
                                source = "APP",
                                direction = sig.direction,
                                entry = sig.entry,
                                stopLoss = sig.stopLoss,
                                takeProfit = sig.takeProfit,
                                confidence = sig.confidence,
                                rsi = sig.rsi,
                                notes = "$strategyLabel • Fixed SL/TP"
                            )
                        )
                        if (prefs.getBoolean("notifications_enabled", true)) {
                            notifySignal(app, snap.asset, sig, strategyLabel)
                        }
                    }
                } else {
                    // No setup on this scan: clear any stale signal from an earlier scan.
                    editor.putString("${prefix}signal", "NO SETUP")
                    editor.putString("${prefix}detail", DEFAULT_DETAIL)
                    if (snap.asset == Asset.BTCUSDT) {
                        editor.putString("lastSignal", "NO SETUP")
                        editor.putString("lastSignalDetail", DEFAULT_DETAIL)
                    }
                }
            } else {
                editor.putString("${prefix}status", snap.status)
                editor.putString("${prefix}error", snap.error)
                editor.putString("${prefix}signal", "NO SETUP")
                editor.putString("${prefix}detail", DEFAULT_DETAIL)
                if (snap.asset == Asset.BTCUSDT) {
                    editor.putString("lastStatus", snap.status)
                    editor.putString("lastError", snap.error)
                    editor.putString("lastSignal", "NO SETUP")
                }
            }
        }
        editor.apply()
        return anyOk
    }

    fun readAssetStates(context: Context): List<AssetUiState> {
        val prefs = prefs(context)
        return Asset.entries.map { asset ->
            val p = "asset_${asset.id}_"
            AssetUiState(
                asset = asset,
                price = prefs.getString("${p}price", "—") ?: "—",
                status = prefs.getString("${p}status", "READY") ?: "READY",
                error = prefs.getString("${p}error", "") ?: "",
                rsi = prefs.getString("${p}rsi", "—") ?: "—",
                vwap = prefs.getString("${p}vwap", "—") ?: "—",
                emaFast = prefs.getString("${p}ema_fast", "—") ?: "—",
                emaSlow = prefs.getString("${p}ema_slow", "—") ?: "—",
                fib618 = prefs.getString("${p}fib618", "—") ?: "—",
                signal = prefs.getString("${p}signal", "NO SETUP") ?: "NO SETUP",
                signalDetail = prefs.getString("${p}detail", DEFAULT_DETAIL) ?: DEFAULT_DETAIL,
                lastScan = prefs.getString("${p}scan_time", "—") ?: "—"
            )
        }
    }

    fun buildMarketSummary(context: Context): String {
        return readAssetStates(context).joinToString("\n") { s ->
            if (s.price == "—") {
                "${s.asset.label} (${s.asset.id}): status=${s.status}, error=${s.error}"
            } else {
                "${s.asset.label} (${s.asset.id}): price=${s.price}, RSI14=${s.rsi}, VWAP24=${s.vwap}, EMA8=${s.emaFast}, EMA21=${s.emaSlow}, Fib61.8=${s.fib618}, latestSignal=${s.signal}"
            }
        }
    }

    fun fmt(value: Double, decimals: Int = 2): String =
        String.format(Locale.US, "%.${decimals}f", value)

    private fun notifySignal(context: Context, asset: Asset, signal: Signal, strategyName: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_SIGNALS, "SmartTrade Signals", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val d = asset.priceDecimals
        val text = "Entry ${fmt(signal.entry, d)}  •  SL ${fmt(signal.stopLoss, d)}  •  TP ${fmt(signal.takeProfit, d)}"
        val notification = NotificationCompat.Builder(context, CHANNEL_SIGNALS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("${asset.label} ${signal.direction} setup")
            .setContentText(text)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "$strategyName (Fixed SL/TP)\n$text\nConfidence ${(signal.confidence * 100).toInt()}%  •  RSI ${String.format(Locale.US, "%.1f", signal.rsi)}\nNot financial advice. Trading involves risk."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        manager.notify(1001 + asset.ordinal, notification)
    }
}
