package com.smarttradehub.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val BgDeep = Color(0xFF090D16)
private val SurfaceDark = Color(0xFF121826)
private val SurfaceElevated = Color(0xFF182235)
private val TextPrimary = Color(0xFFF3F6FC)
private val TextMuted = Color(0xFF8B98B0)
private val AccentViolet = Color(0xFF7B61FF)
private val AccentCyan = Color(0xFF22D3EE)
private val BullGreen = Color(0xFF10E09A)
private val BearRed = Color(0xFFFF5C72)
private val WarnAmber = Color(0xFFF5B742)

class MainActivity : ComponentActivity() {
    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = BtcScanEngine.prefs(this)
        seedDefaults(prefs)
        if (prefs.getBoolean("scanner_running", true)) {
            startScanner(this, prefs)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
        enableEdgeToEdge()
        setContent { SmartTradeTheme { SmartTradeApp(this, prefs) } }
    }
}

@Composable
private fun SmartTradeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentViolet,
            onPrimary = Color.White,
            secondary = AccentCyan,
            background = BgDeep,
            surface = SurfaceDark,
            onSurface = TextPrimary,
            surfaceVariant = SurfaceElevated,
            onSurfaceVariant = TextMuted
        ),
        content = content
    )
}

@Composable
fun SmartTradeApp(activity: ComponentActivity, prefs: SharedPreferences) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var scannerRunning by remember { mutableStateOf(prefs.getBoolean("scanner_running", true)) }
    var serviceAlive by remember { mutableStateOf(prefs.getBoolean("service_alive", false)) }
    var lastScan by remember { mutableStateOf(prefs.getString("lastScan", "—") ?: "—") }
    var intervalMinutes by remember { mutableIntStateOf(prefs.getInt("interval_minutes", 15)) }
    var assetStates by remember { mutableStateOf(BtcScanEngine.readAssetStates(activity)) }
    var batteryExempt by remember { mutableStateOf(isBatteryExempt(activity)) }
    var isScanningNow by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { shared, key ->
            when (key) {
                "scanner_running" -> scannerRunning = shared.getBoolean(key, false)
                "service_alive" -> serviceAlive = shared.getBoolean(key, false)
                "lastScan" -> {
                    lastScan = shared.getString(key, "—") ?: "—"
                    assetStates = BtcScanEngine.readAssetStates(activity)
                }
                "interval_minutes" -> intervalMinutes = shared.getInt(key, 15)
            }
            if (key != null && key.startsWith("asset_")) {
                assetStates = BtcScanEngine.readAssetStates(activity)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "ambient")
    val shimmerShift by infiniteTransition.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer"
    )

    Scaffold(
        containerColor = BgDeep,
        bottomBar = {
            GtaoBottomBar(selectedTab = selectedTab, onSelect = { selectedTab = it })
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF1A233A), BgDeep),
                        center = Offset(180f, 120f),
                        radius = 1200f
                    )
                )
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> DashboardTab(
                    activity = activity,
                    prefs = prefs,
                    scannerRunning = scannerRunning,
                    serviceAlive = serviceAlive,
                    lastScan = lastScan,
                    intervalMinutes = intervalMinutes,
                    assetStates = assetStates,
                    batteryExempt = batteryExempt,
                    isScanningNow = isScanningNow,
                    shimmerShift = shimmerShift,
                    onToggleScanner = { checked ->
                        scannerRunning = checked
                        prefs.edit().putBoolean("scanner_running", checked).apply()
                        if (checked) startScanner(activity, prefs) else stopScanner(activity)
                    },
                    onScanNow = {
                        if (!isScanningNow) {
                            isScanningNow = true
                            scope.launch {
                                withContext(Dispatchers.IO) { BtcScanEngine.runOnce(activity) }
                                assetStates = BtcScanEngine.readAssetStates(activity)
                                lastScan = prefs.getString("lastScan", "—") ?: "—"
                                isScanningNow = false
                            }
                        }
                    },
                    onRequestBattery = {
                        requestBatteryExemption(activity)
                        batteryExempt = isBatteryExempt(activity)
                    }
                )
                1 -> HistoryTab(activity = activity)
                2 -> AiChatTab(activity = activity)
                3 -> SettingsTab(
                    activity = activity,
                    prefs = prefs,
                    onIntervalChanged = { newInterval ->
                        intervalMinutes = newInterval
                        if (scannerRunning) startScanner(activity, prefs)
                    }
                )
            }
        }
    }
    DisclaimerGate(prefs)
}

@Composable
private fun GtaoBottomBar(selectedTab: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf(
        Triple("Dashboard", Icons.Filled.Dashboard, 0),
        Triple("History", Icons.Filled.History, 1),
        Triple("AI Chat", Icons.Filled.Chat, 2),
        Triple("Settings", Icons.Filled.Settings, 3)
    )
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).drawBehind {
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)),
                topLeft = Offset(0f, -10f),
                size = Size(size.width, size.height + 18f),
                cornerRadius = CornerRadius(44f, 44f)
            )
        }
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SurfaceElevated.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f)))),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                tabs.forEach { tab ->
                    val active = selectedTab == tab.third
                    Surface(
                        onClick = { onSelect(tab.third) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (active) AccentViolet.copy(alpha = 0.25f) else Color.Transparent,
                        border = if (active) BorderStroke(1.dp, AccentViolet.copy(alpha = 0.55f)) else null
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                imageVector = tab.second,
                                contentDescription = tab.first,
                                tint = if (active) Color.White else TextMuted,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = tab.first,
                                color = if (active) Color.White else TextMuted,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardTab(
    activity: ComponentActivity,
    prefs: SharedPreferences,
    scannerRunning: Boolean,
    serviceAlive: Boolean,
    lastScan: String,
    intervalMinutes: Int,
    assetStates: List<AssetUiState>,
    batteryExempt: Boolean,
    isScanningNow: Boolean,
    shimmerShift: Float,
    onToggleScanner: (Boolean) -> Unit,
    onScanNow: () -> Unit,
    onRequestBattery: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("SmartTrade Hub", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                Text("Parallel Scanner  •  BTC  •  XAU  •  EUR", style = MaterialTheme.typography.labelMedium, color = TextMuted)
            }
            StatusPill(
                text = if (scannerRunning && serviceAlive) "LIVE 24/7" else if (scannerRunning) "ARMED" else "PAUSED",
                color = if (scannerRunning) BullGreen else BearRed
            )
        }

        // Hero Monitor Card + Planar Reflection
        Column(modifier = Modifier.fillMaxWidth()) {
            HeroMonitorCard(
                scannerRunning = scannerRunning,
                serviceAlive = serviceAlive,
                intervalMinutes = intervalMinutes,
                lastScan = lastScan,
                batteryExempt = batteryExempt,
                shimmerShift = shimmerShift,
                onToggleScanner = onToggleScanner
            )
            // Planar reflection directly beneath the hero card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .padding(horizontal = 10.dp)
                    .graphicsLayer {
                        scaleY = -1f
                        alpha = 0.24f
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(listOf(Color.Black, Color.Transparent)),
                            blendMode = BlendMode.DstIn
                        )
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(AccentViolet.copy(alpha = 0.35f), SurfaceElevated.copy(alpha = 0.5f))
                        )
                    )
            )
        }

        // Quick Actions
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onScanNow,
                enabled = !isScanningNow,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentViolet)
            ) {
                Text(if (isScanningNow) "Scanning..." else "Scan All Now", fontWeight = FontWeight.Bold)
            }
            if (!batteryExempt) {
                OutlinedButton(
                    onClick = onRequestBattery,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.6f))
                ) {
                    Text("Allow 24/7", color = WarnAmber, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Text("Live Asset Feeds (Parallel 1M • 200 candles)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary)

        assetStates.forEach { state ->
            AssetCard(state = state, shimmerShift = shimmerShift)
        }

        RiskBanner()

        Text(
            text = "Strategies: Fib/VWAP/EMA, Bollinger, Breakout, RSI Extreme • Fixed ATR SL/TP only (no trailing). Not financial advice.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
    }
}

@Composable
private fun HeroMonitorCard(
    scannerRunning: Boolean,
    serviceAlive: Boolean,
    intervalMinutes: Int,
    lastScan: String,
    batteryExempt: Boolean,
    shimmerShift: Float,
    onToggleScanner: (Boolean) -> Unit
) {
    GtaoSurfaceCard(
        cornerRadius = 22.dp,
        shimmerShift = if (scannerRunning) shimmerShift else -1f,
        glowColor = if (scannerRunning) AccentViolet else BearRed
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("24/7 PARALLEL ENGINE", style = MaterialTheme.typography.labelSmall, color = AccentCyan, fontWeight = FontWeight.Bold)
                    Text(
                        if (scannerRunning && serviceAlive) "Scanning BTC, Gold & EUR"
                        else if (scannerRunning) "Starting background service..."
                        else "Scanner paused",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                Switch(checked = scannerRunning, onCheckedChange = onToggleScanner)
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MiniStat("INTERVAL", "${intervalMinutes}m")
                MiniStat("LAST SCAN", formatShortTime(lastScan))
                MiniStat("BATTERY", if (batteryExempt) "UNRESTRICTED" else "RESTRICTED")
            }
        }
    }
}

@Composable
private fun AssetCard(state: AssetUiState, shimmerShift: Float) {
    val statusColor = when (state.status) {
        "OK" -> BullGreen
        "NO KEY" -> WarnAmber
        "ERROR" -> BearRed
        else -> TextMuted
    }
    val signalColor = when {
        state.signal.startsWith("BUY") -> BullGreen
        state.signal.startsWith("SELL") -> BearRed
        else -> TextMuted
    }

    GtaoSurfaceCard(
        cornerRadius = 18.dp,
        shimmerShift = if (state.status == "OK") shimmerShift else -1f,
        glowColor = signalColor
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.asset.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                        StatusPill(state.asset.source, AccentCyan)
                    }
                    Text(state.price, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPill(state.status, statusColor)
                    StatusPill(state.signal, signalColor)
                }
            }

            if (state.error.isNotBlank()) {
                Text(state.error, color = WarnAmber, style = MaterialTheme.typography.bodySmall)
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MiniStat("RSI 14", state.rsi)
                    MiniStat("VWAP 24", state.vwap)
                    MiniStat("EMA 8/21", "${state.emaFast}/${state.emaSlow}")
                    MiniStat("FIB 61.8", state.fib618)
                }
            }

            Text(state.signalDetail, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
    }
}

@Composable
private fun GtaoSurfaceCard(
    cornerRadius: Dp,
    shimmerShift: Float,
    glowColor: Color,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                // Soft contact shadow + GTAO crevice darkening
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.52f),
                    topLeft = Offset(4f, 10f),
                    size = Size(size.width - 8f, size.height),
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                )
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.1f),
                        radius = size.maxDimension * 0.8f
                    ),
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                )
            }
    ) {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = SurfaceDark,
            border = BorderStroke(
                1.dp,
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f),
                        glowColor.copy(alpha = 0.25f),
                        Color.Black.copy(alpha = 0.55f)
                    )
                )
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        // Procedural micro-texture + directional key lighting + animated displacement sheen
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.05f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.22f)
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, size.height)
                            )
                        )
                        val step = 18f
                        var y = 0f
                        while (y < size.height) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.015f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1f
                            )
                            y += step
                        }
                        if (shimmerShift >= 0f) {
                            val xCenter = size.width * shimmerShift
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.045f), Color.Transparent),
                                    startX = xCenter - 160f,
                                    endX = xCenter + 160f
                                )
                            )
                        }
                    }
            ) {
                content()
            }
        }
    }
}

@Composable
private fun HistoryTab(activity: ComponentActivity) {
    val store = remember { TradeHistoryStore(activity) }
    var sourceFilter by remember { mutableStateOf("ALL") }
    var assetFilter by remember { mutableStateOf("ALL") }
    var directionFilter by remember { mutableStateOf("ALL") }
    var trades by remember { mutableStateOf(store.query(assetFilter, sourceFilter, directionFilter)) }

    fun reload() {
        trades = store.query(assetFilter, sourceFilter, directionFilter)
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Trade History", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                Text("${trades.size} saved setups (App + AI Chatbot)", style = MaterialTheme.typography.labelMedium, color = TextMuted)
            }
            if (trades.isNotEmpty()) {
                TextButton(onClick = { store.clearAll(); reload() }) {
                    Text("Clear", color = BearRed)
                }
            }
        }

        RiskBanner("⚠ Saved setups and signals are for information only — not financial advice. Verify before acting.")

        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ALL" to "All Sources", "APP" to "App Scanner", "CHATBOT" to "AI Chatbot").forEach { (id, label) ->
                FilterChip(selected = sourceFilter == id, onClick = { sourceFilter = id; reload() }, label = { Text(label) })
            }
        }

        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ALL" to "All Assets", "BTCUSDT" to "BTC/USDT", "XAUUSD" to "XAU/USD (PAXG)", "EURUSD" to "EUR/USD").forEach { (id, label) ->
                FilterChip(selected = assetFilter == id, onClick = { assetFilter = id; reload() }, label = { Text(label) })
            }
            listOf("ALL" to "Any Dir", "BUY" to "BUY", "SELL" to "SELL").forEach { (id, label) ->
                FilterChip(selected = directionFilter == id, onClick = { directionFilter = id; reload() }, label = { Text(label) })
            }
        }

        if (trades.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No matching trade setups yet.\nApp signals and AI Chatbot setups appear here.", color = TextMuted, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                items(trades, key = { it.id }) { trade ->
                    val dirColor = if (trade.direction == "BUY") BullGreen else BearRed
                    val decimals = Asset.byId(trade.assetId).priceDecimals
                    GtaoSurfaceCard(cornerRadius = 16.dp, shimmerShift = -1f, glowColor = dirColor) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(trade.assetLabel, fontWeight = FontWeight.Bold, color = TextPrimary, modifier = Modifier.weight(1f))
                                StatusPill(trade.source, if (trade.source == "APP") AccentCyan else AccentViolet)
                                Spacer(modifier = Modifier.width(6.dp))
                                StatusPill(trade.direction, dirColor)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                MiniStat("ENTRY", BtcScanEngine.fmt(trade.entry, decimals))
                                MiniStat("SL (FIXED)", BtcScanEngine.fmt(trade.stopLoss, decimals))
                                MiniStat("TP (FIXED)", BtcScanEngine.fmt(trade.takeProfit, decimals))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${formatShortTime(trade.timestamp.toString())}  •  ${trade.notes}", style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.weight(1f))
                                TextButton(onClick = { store.deleteById(trade.id); reload() }) {
                                    Text("Delete", color = TextMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}




@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiChatTab(activity: ComponentActivity) {
    val historyStore = remember { ChatHistoryStore(activity) }
    var sessions by remember { mutableStateOf(historyStore.getSessions()) }
    var activeSessionId by remember { mutableStateOf(sessions.firstOrNull()?.id ?: historyStore.createSession("New Chat")) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var selectedProvider by remember { mutableStateOf(KeyStore.getSelectedProvider(activity)) }
    var customModel by remember { mutableStateOf(KeyStore.getAiModelOverride(activity, selectedProvider)) }
    val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager

    fun loadMessages(sessionId: Long) {
        activeSessionId = sessionId
        messages.clear()
        scope.launch(Dispatchers.IO) {
            val saved = historyStore.getMessages(sessionId)
            withContext(Dispatchers.Main) {
                if (saved.isEmpty()) {
                    messages.add(ChatMessage("assistant", "New chat started. Ask about BTC, Gold, or EUR. Not financial advice."))
                } else {
                    messages.addAll(saved.map { ChatMessage(it.role, it.text, it.providerLabel) })
                }
            }
        }
    }

    LaunchedEffect(Unit) { loadMessages(activeSessionId) }

    fun sendPrompt(text: String) {
        if (text.isBlank() || isLoading) return
        val userText = text.trim()
        // Previous turns (without the new user message, which is sent separately).
        val priorHistory = messages.toList()
        val sessionId = activeSessionId
        prompt = ""
        messages.add(ChatMessage("user", userText))
        scope.launch(Dispatchers.IO) {
            historyStore.insert(ChatMessagePersistent(sessionId = sessionId, role = "user", text = userText, providerLabel = selectedProvider.label, timestamp = System.currentTimeMillis()))
        }
        isLoading = true
        scope.launch {
            val apiKey = KeyStore.getAiKey(activity, selectedProvider)
            val summary = BtcScanEngine.buildMarketSummary(activity)
            val result = withContext(Dispatchers.IO) {
                AiChatClient.ask(activity, selectedProvider, apiKey, userText, summary, Asset.entries, priorHistory)
            }
            result.onSuccess { msg ->
                messages.add(msg)
                scope.launch(Dispatchers.IO) {
                    historyStore.insert(ChatMessagePersistent(sessionId = sessionId, role = "assistant", text = msg.text, providerLabel = msg.providerLabel, timestamp = System.currentTimeMillis()))
                }
            }.onFailure { err ->
                val error = "Error (" + selectedProvider.label + "): " + err.message
                messages.add(ChatMessage("assistant", error, selectedProvider.label))
                scope.launch(Dispatchers.IO) {
                    historyStore.insert(ChatMessagePersistent(sessionId = sessionId, role = "assistant", text = error, providerLabel = selectedProvider.label, timestamp = System.currentTimeMillis()))
                }
            }
            isLoading = false
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text("Chat Sessions", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                HorizontalDivider()
                NavigationDrawerItem(
                    label = { Text("+ New Chat") },
                    selected = false,
                    onClick = {
                        val newId = historyStore.createSession("Chat ${sessions.size + 1}")
                        sessions = historyStore.getSessions()
                        loadMessages(newId)
                        scope.launch { drawerState.close() }
                    }
                )
                sessions.forEach { session ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NavigationDrawerItem(
                            label = { Text(session.title) },
                            selected = activeSessionId == session.id,
                            onClick = { loadMessages(session.id); scope.launch { drawerState.close() } },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            historyStore.deleteSession(session.id)
                            sessions = historyStore.getSessions()
                            if (activeSessionId == session.id) {
                                val nextId = sessions.firstOrNull()?.id ?: historyStore.createSession("New Chat")
                                sessions = historyStore.getSessions()
                                loadMessages(nextId)
                            }
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete chat", tint = TextMuted)
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("AI Market Analyst", color = TextPrimary) },
                    navigationIcon = { IconButton(onClick = { scope.launch { drawerState.open() } }) { Icon(Icons.Default.Menu, null) } }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProvider.entries.forEach { provider ->
                        val hasKey = KeyStore.hasAiKeys(activity, provider)
                        FilterChip(
                            selected = selectedProvider == provider,
                            onClick = {
                                selectedProvider = provider
                                KeyStore.setSelectedProvider(activity, provider)
                                customModel = KeyStore.getAiModelOverride(activity, provider)
                            },
                            label = { Text("${provider.label}${if (hasKey) "" else " (No Key)"}") }
                        )
                    }
                }

                RiskBanner(Disclaimers.AI_NOTE)

                OutlinedTextField(
                    value = customModel,
                    onValueChange = { newValue -> customModel = newValue; KeyStore.setAiModel(activity, selectedProvider, newValue.trim()) },
                    label = { Text("Model for ${selectedProvider.label}") },
                    placeholder = { Text(selectedProvider.model) },
                    supportingText = { Text("Optional — leave blank to use ${selectedProvider.model}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(messages) { msg ->
                        val isUser = msg.role == "user"
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart) {
                            GtaoSurfaceCard(cornerRadius = 16.dp, shimmerShift = -1f, glowColor = if (isUser) AccentViolet else AccentCyan) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(if (isUser) "YOU" else (msg.providerLabel.ifBlank { "AI ANALYST" }), style = MaterialTheme.typography.labelSmall, color = if (isUser) AccentViolet else AccentCyan, fontWeight = FontWeight.Bold)
                                    Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    if (!isUser) {
                                        Text("Not financial advice — AI can be wrong.", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { clipboard.setPrimaryClip(android.content.ClipData.newPlainText("SmartTrade Hub chat", msg.text)) }) { Text("Copy", color = TextMuted) }
                                        if (msg.extractedSetup != null) StatusPill("Saved setup", BullGreen)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = prompt, onValueChange = { prompt = it }, placeholder = { Text("Ask about BTC, Gold, EUR...") }, modifier = Modifier.weight(1f), singleLine = true)
                    Button(onClick = { sendPrompt(prompt) }, enabled = !isLoading && prompt.isNotBlank(), shape = RoundedCornerShape(12.dp)) { Text(if (isLoading) "..." else "Send") }
                }
            }
        }
    }
}
@Composable
private fun SettingsTab(
    activity: ComponentActivity,
    prefs: SharedPreferences,
    onIntervalChanged: (Int) -> Unit
) {
    var tdKey by remember { mutableStateOf(KeyStore.getTwelveDataKeys(activity)) }
    var geminiKey by remember { mutableStateOf(KeyStore.getAiKeys(activity, AiProvider.GEMINI)) }
    var openRouterKey by remember { mutableStateOf(KeyStore.getAiKeys(activity, AiProvider.OPENROUTER)) }
    var groqKey by remember { mutableStateOf(KeyStore.getAiKeys(activity, AiProvider.GROQ)) }
    var nvidiaKey by remember { mutableStateOf(KeyStore.getAiKeys(activity, AiProvider.NVIDIA)) }
    var geminiModel by remember { mutableStateOf(KeyStore.getAiModelOverride(activity, AiProvider.GEMINI)) }
    var openRouterModel by remember { mutableStateOf(KeyStore.getAiModelOverride(activity, AiProvider.OPENROUTER)) }
    var groqModel by remember { mutableStateOf(KeyStore.getAiModelOverride(activity, AiProvider.GROQ)) }
    var nvidiaModel by remember { mutableStateOf(KeyStore.getAiModelOverride(activity, AiProvider.NVIDIA)) }
    var showKeys by remember { mutableStateOf(false) }
    var savedBanner by remember { mutableStateOf("") }

    var interval by remember { mutableIntStateOf(prefs.getInt("interval_minutes", 15)) }
    var slAtr by remember { mutableStateOf(prefs.getString("sl_atr", "1.5") ?: "1.5") }
    var tpAtr by remember { mutableStateOf(prefs.getString("tp_atr", "3.0") ?: "3.0") }
    var notifications by remember { mutableStateOf(prefs.getBoolean("notifications_enabled", true)) }
    val defaultStrategies = setOf("fib_vwap_ema")
    var selectedStrategies by remember {
        mutableStateOf(
            prefs.getString("enabled_strategies", defaultStrategies.joinToString(","))!!
                .split(",").filter { it.isNotBlank() }.toSet()
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Settings & API Keys", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = TextPrimary)

        GtaoSurfaceCard(cornerRadius = 18.dp, shimmerShift = -1f, glowColor = AccentCyan) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Local API Keys (Persisted on Device)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showKeys = !showKeys }) {
                        Text(if (showKeys) "Hide" else "Show")
                    }
                }
                val vis = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()
                OutlinedTextField(value = tdKey, onValueChange = { tdKey = it }, label = { Text("TwelveData Keys (comma-separated, auto rotation)") }, singleLine = true, visualTransformation = vis, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = geminiKey, onValueChange = { geminiKey = it }, label = { Text("Gemini Keys (comma-separated, auto rotation)") }, singleLine = true, visualTransformation = vis, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = openRouterKey, onValueChange = { openRouterKey = it }, label = { Text("OpenRouter Keys (comma-separated, auto rotation)") }, singleLine = true, visualTransformation = vis, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = groqKey, onValueChange = { groqKey = it }, label = { Text("Groq Keys (comma-separated, auto rotation)") }, singleLine = true, visualTransformation = vis, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = nvidiaKey, onValueChange = { nvidiaKey = it }, label = { Text("NVIDIA NIM Keys (comma-separated, auto rotation)") }, singleLine = true, visualTransformation = vis, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = geminiModel, onValueChange = { geminiModel = it }, label = { Text("Gemini model override (empty = default)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = openRouterModel, onValueChange = { openRouterModel = it }, label = { Text("OpenRouter model override (empty = default)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = groqModel, onValueChange = { groqModel = it }, label = { Text("Groq model override (empty = default)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = nvidiaModel, onValueChange = { nvidiaModel = it }, label = { Text("NVIDIA model override (empty = default)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Button(
                    onClick = {
                        KeyStore.setTwelveDataKeys(activity, tdKey)
                        KeyStore.setAiKeys(activity, AiProvider.GEMINI, geminiKey)
                        KeyStore.setAiKeys(activity, AiProvider.OPENROUTER, openRouterKey)
                        KeyStore.setAiKeys(activity, AiProvider.GROQ, groqKey)
                        KeyStore.setAiKeys(activity, AiProvider.NVIDIA, nvidiaKey)
                        KeyStore.setAiModel(activity, AiProvider.GEMINI, geminiModel)
                        KeyStore.setAiModel(activity, AiProvider.OPENROUTER, openRouterModel)
                        KeyStore.setAiModel(activity, AiProvider.GROQ, groqModel)
                        KeyStore.setAiModel(activity, AiProvider.NVIDIA, nvidiaModel)
                        savedBanner = "API keys and model overrides saved permanently on device storage."
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save API Keys Locally", fontWeight = FontWeight.Bold)
                }
                if (savedBanner.isNotBlank()) {
                    Text(savedBanner, color = BullGreen, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        GtaoSurfaceCard(cornerRadius = 18.dp, shimmerShift = -1f, glowColor = AccentViolet) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Scanner & Strategy (Fixed SL/TP)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("Strategies (select one or more)", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                Strategies.all.forEach { strategy ->
                    val enabled = strategy.id in selectedStrategies
                    FilterChip(
                        selected = enabled,
                        onClick = {
                            selectedStrategies = if (enabled) selectedStrategies - strategy.id
                            else selectedStrategies + strategy.id
                        },
                        label = { Text(strategy.label) }
                    )
                }
                Text("Scan Interval", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 15, 30, 60).forEach { value ->
                        FilterChip(selected = interval == value, onClick = { interval = value }, label = { Text("${value}m") })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = slAtr, onValueChange = { slAtr = it }, label = { Text("SL ATR") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = tpAtr, onValueChange = { tpAtr = it }, label = { Text("TP ATR") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Local signal notifications", modifier = Modifier.weight(1f), color = TextPrimary)
                    Switch(checked = notifications, onCheckedChange = { notifications = it })
                }
                Button(
                    onClick = {
                        val slValue = slAtr.trim().toDoubleOrNull()
                        val tpValue = tpAtr.trim().toDoubleOrNull()
                        if (slValue == null || tpValue == null || slValue <= 0.0 || tpValue <= 0.0) {
                            savedBanner = "Invalid SL/TP: enter positive ATR multipliers (e.g. 1.5 and 3.0)."
                        } else if (selectedStrategies.isEmpty()) {
                            savedBanner = "Select at least one strategy."
                        } else {
                            prefs.edit()
                                .putInt("interval_minutes", interval)
                                .putString("sl_atr", slValue.toString())
                                .putString("tp_atr", tpValue.toString())
                                .putBoolean("notifications_enabled", notifications)
                                .putString("enabled_strategies", selectedStrategies.joinToString(","))
                                .commit()
                            onIntervalChanged(interval)
                            savedBanner = "Scanner settings saved."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save Scanner Settings", fontWeight = FontWeight.Bold)
                }
            }
        }

        RiskDisclaimerCard()
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted, fontSize = 10.sp)
        Text(value, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

private fun seedDefaults(prefs: SharedPreferences) {
    prefs.edit().apply {
        if (!prefs.contains("scanner_running")) putBoolean("scanner_running", true)
        if (!prefs.contains("notifications_enabled")) putBoolean("notifications_enabled", true)
        if (!prefs.contains("interval_minutes")) putInt("interval_minutes", 15)
        if (!prefs.contains("fib_window")) putInt("fib_window", 40)
        if (!prefs.contains("vwap_period")) putInt("vwap_period", 24)
        if (!prefs.contains("ema_fast")) putInt("ema_fast", 8)
        if (!prefs.contains("ema_slow")) putInt("ema_slow", 21)
        if (!prefs.contains("sl_atr")) putString("sl_atr", "1.5")
        if (!prefs.contains("tp_atr")) putString("tp_atr", "3.0")
        if (!prefs.contains("enabled_strategies")) putString("enabled_strategies", "fib_vwap_ema")
        apply()
    }
}

private fun startScanner(context: Context, prefs: SharedPreferences) {
    BtcScannerService.start(context)
    val minutes = prefs.getInt("interval_minutes", 15).coerceAtLeast(15).toLong()
    val request = PeriodicWorkRequestBuilder<BtcScannerWorker>(minutes, TimeUnit.MINUTES)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("btc_scanner", ExistingPeriodicWorkPolicy.UPDATE, request)
}

private fun stopScanner(context: Context) {
    BtcScannerService.stop(context)
    WorkManager.getInstance(context).cancelUniqueWork("btc_scanner")
}

private fun isBatteryExempt(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun requestBatteryExemption(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try { context.startActivity(intent) } catch (_: Exception) {}
}

private fun formatShortTime(value: String): String = try {
    if (value == "—" || value == "-") "—"
    else SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(value.toLong()))
} catch (_: Exception) { value }
