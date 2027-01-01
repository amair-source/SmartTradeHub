package com.smarttradehub.app

import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties

/** Central place for every risk disclaimer shown in the app, notifications and AI prompts. */
object Disclaimers {
    const val SHORT =
        "⚠ Not financial advice. SmartTrade Hub is for education/information only. " +
            "Signals, AI content and third-party data can be wrong. Trading involves substantial " +
            "risk of loss, including all capital. Do your own research."

    const val AI_NOTE =
        "AI responses can be inaccurate or hallucinated and are not financial advice. Verify independently before acting."

    const val NOTIFICATION = "Not financial advice. Trading involves risk."

    const val FULL =
        "SmartTrade Hub is provided for educational and informational purposes only.\n\n" +
            "1. NOT FINANCIAL ADVICE. Nothing in this app — including scanner signals, indicators, " +
            "saved trade setups, notifications, or AI chat responses — is financial, investment, trading, " +
            "tax or legal advice, or a recommendation or solicitation to buy or sell any asset. No advisory " +
            "or fiduciary relationship is created.\n\n" +
            "2. HIGH RISK. Trading and investing in crypto, forex, metals and other markets involves " +
            "substantial risk and can result in the loss of all your capital. Algorithmic signals and past " +
            "performance do not guarantee future results.\n\n" +
            "3. NO GUARANTEE. Market data comes from third-party providers (e.g. Binance, TwelveData) and " +
            "may be delayed, incomplete or inaccurate. Algorithmic signals and AI-generated content can be " +
            "wrong, outdated or hallucinated. Background scans and notifications may be delayed or missed.\n\n" +
            "4. YOUR RESPONSIBILITY. You are solely responsible for your own research, risk management, " +
            "trades and decisions, and for complying with the laws and tax rules that apply to you. Consult " +
            "a licensed professional before making financial decisions.\n\n" +
            "5. NO LIABILITY. This software is provided \"AS IS\" without warranties of any kind. To the " +
            "maximum extent permitted by law, the developers and contributors are not liable for any direct " +
            "or indirect loss or damage arising from use of or reliance on this app.\n\n" +
            "By using SmartTrade Hub you acknowledge and accept this disclaimer."
}

private val DisclaimerAmber = Color(0xFFF5B742)
private val DisclaimerSurface = Color(0xFF121826)
private val DisclaimerText = Color(0xFFF3F6FC)
private val DisclaimerMuted = Color(0xFF8B98B0)

/** Blocking first-run acknowledgement dialog; cannot be dismissed without accepting. */
@Composable
fun DisclaimerGate(prefs: SharedPreferences) {
    var accepted by remember { mutableStateOf(prefs.getBoolean("disclaimer_accepted", false)) }
    if (accepted) return
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        containerColor = DisclaimerSurface,
        title = {
            Text(
                "⚠ Risk Disclaimer & Terms",
                color = DisclaimerAmber,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    Disclaimers.FULL,
                    color = DisclaimerText,
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 18.sp
                )
                Text(
                    "By tapping \"I Understand & Accept\", you confirm that you have read, understood and accepted this disclaimer.",
                    color = DisclaimerMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    prefs.edit().putBoolean("disclaimer_accepted", true).apply()
                    accepted = true
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("I Understand & Accept", fontWeight = FontWeight.Bold)
            }
        }
    )
}

/** Amber warning banner shown on every tab. */
@Composable
fun RiskBanner(text: String = Disclaimers.SHORT) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DisclaimerAmber.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, DisclaimerAmber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text("⚠", color = DisclaimerAmber, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                color = DisclaimerAmber,
                style = MaterialTheme.typography.labelSmall,
                lineHeight = 16.sp
            )
        }
    }
}

/** Full disclaimer card shown at the bottom of Settings. */
@Composable
fun RiskDisclaimerCard() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DisclaimerSurface,
        border = BorderStroke(1.dp, DisclaimerAmber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "⚠ Risk Disclaimer & Terms",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = DisclaimerAmber
            )
            Text(
                Disclaimers.FULL,
                style = MaterialTheme.typography.bodySmall,
                color = DisclaimerText,
                lineHeight = 18.sp
            )
        }
    }
}
