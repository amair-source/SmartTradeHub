package com.smarttradehub.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ChatMessage(
    val role: String,
    val text: String,
    val providerLabel: String = "",
    val extractedSetup: TradeRecord? = null
)

object AiChatClient {
    const val MAX_HISTORY_MESSAGES = 12

    fun ask(
        context: Context,
        provider: AiProvider,
        apiKey: String,
        userPrompt: String,
        marketSummary: String,
        selectedAssets: List<Asset>,
        history: List<ChatMessage> = emptyList()
    ): Result<ChatMessage> {
        if (apiKey.isBlank()) {
            return Result.failure(IllegalStateException("Missing ${provider.label} API key."))
        }
        if (selectedAssets.isEmpty()) {
            return Result.failure(IllegalStateException("Select at least one asset."))
        }

        val filteredData = marketSummary.lines().filter { line ->
            selectedAssets.any { line.contains(it.id) }
        }.joinToString("\n")

        val systemPrompt = """
            You are SmartTrade Hub AI Analyst. Analyze the live market data provided below for: ${selectedAssets.joinToString(", ") { it.label }}.
            Strategy context: Fibonacci 61.8% retracement, VWAP(24), EMA(8/21), RSI(14), ATR(14).
            Provide concise, actionable market insights and the highest-probability setup. You are not a licensed financial advisor; never guarantee profits and always state that this is not financial advice.
            If you recommend a concrete trade setup, include ONE line at the end: [SETUP: ASSET_ID|BUY_OR_SELL|ENTRY_PRICE|SL_PRICE|TP_PRICE]

            LIVE MARKET DATA:
            $filteredData
        """.trimIndent()

        val priorTurns = history
            .filter { (it.role == "user" || it.role == "assistant") && it.text.isNotBlank() }
            .filterNot { it.text.startsWith("Error (") || it.text.startsWith("New chat started") }
            .takeLast(MAX_HISTORY_MESSAGES)

        return try {
            val reply = when (provider) {
                AiProvider.GEMINI -> callGemini(provider, apiKey, systemPrompt, userPrompt, priorTurns, context)
                AiProvider.OPENROUTER, AiProvider.GROQ, AiProvider.NVIDIA ->
                    callOpenAiCompatible(provider, apiKey, systemPrompt, userPrompt, priorTurns, context)
            }
            val setup = parseSetup(reply, provider.label)
            if (setup != null) {
                TradeHistoryStore(context).insert(setup)
            }
            Result.success(ChatMessage("assistant", reply, provider.label, setup))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun callGemini(
        provider: AiProvider,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<ChatMessage>,
        context: Context
    ): String {
        val model = KeyStore.getAiModel(context, provider)
        val endpoint = "${provider.endpoint}/$model:generateContent"
        val url = URL(endpoint)
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        conn.doOutput = true

        val contents = JSONArray()
        history.forEach { msg ->
            contents.put(JSONObject().apply {
                put("role", if (msg.role == "assistant") "model" else "user")
                put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
            })
        }
        contents.put(JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
        })

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            })
            put("contents", contents)
        }
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("Gemini HTTP $code: ${body.take(240)}")
        return JSONObject(body).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
    }

    private fun callOpenAiCompatible(
        provider: AiProvider,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<ChatMessage>,
        context: Context
    ): String {
        val model = KeyStore.getAiModel(context, provider)
        val url = URL(provider.endpoint)
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Authorization", "Bearer $apiKey")
        if (provider == AiProvider.OPENROUTER) {
            conn.setRequestProperty("HTTP-Referer", "https://smarttradehub.local")
            conn.setRequestProperty("X-Title", "Smart Trade Hub")
        }
        conn.doOutput = true

        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        history.forEach { msg ->
            messages.put(JSONObject().put("role", msg.role).put("content", msg.text))
        }
        messages.put(JSONObject().put("role", "user").put("content", userPrompt))

        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.3)
        }
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("${provider.label} HTTP $code: ${body.take(240)}")
        return JSONObject(body).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content").trim()
    }

    internal fun parseSetup(text: String, providerLabel: String, now: Long = System.currentTimeMillis()): TradeRecord? {
        val regex = Regex("""\[SETUP:\s*([A-Z0-9/]+)\s*\|\s*(BUY|SELL)\s*\|\s*([0-9.,]+)\s*\|\s*([0-9.,]+)\s*\|\s*([0-9.,]+)\s*]""", RegexOption.IGNORE_CASE)
        val match = regex.find(text) ?: return null
        val rawAsset = match.groupValues[1].uppercase().replace("/", "")
        val asset = Asset.find(rawAsset) ?: return null
        val entry = match.groupValues[3].replace(",", "").toDoubleOrNull() ?: return null
        val stopLoss = match.groupValues[4].replace(",", "").toDoubleOrNull() ?: return null
        val takeProfit = match.groupValues[5].replace(",", "").toDoubleOrNull() ?: return null
        val direction = match.groupValues[2].uppercase()
        if (entry <= 0.0 || stopLoss <= 0.0 || takeProfit <= 0.0) return null
        // Reject setups whose stop/target sit on the wrong side of the entry.
        val validRisk = if (direction == "BUY") stopLoss < entry && takeProfit > entry else stopLoss > entry && takeProfit < entry
        if (!validRisk) return null
        return TradeRecord(
            timestamp = now,
            assetId = asset.id,
            assetLabel = asset.label,
            source = "CHATBOT",
            direction = direction,
            entry = entry,
            stopLoss = stopLoss,
            takeProfit = takeProfit,
            confidence = 0.75,
            rsi = 0.0,
            notes = "Suggested by $providerLabel"
        )
    }
}
