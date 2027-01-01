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
    fun ask(
        context: Context,
        provider: AiProvider,
        apiKey: String,
        userPrompt: String,
        marketSummary: String,
        selectedAssets: List<Asset>
    ): Result<ChatMessage> {
        if (apiKey.isBlank()) {
            return Result.failure(IllegalStateException("Missing ${provider.label} API key."))
        }
        
        val filteredData = marketSummary.lines().filter { line ->
            selectedAssets.any { line.contains(it.id) }
        }.joinToString("\n")

        val systemPrompt = """
            You are SmartTrade Hub AI Analyst. Analyze the live market data provided below for: ${selectedAssets.joinToString(", ") { it.label }}.
            Strategy context: Fibonacci 61.8% retracement, VWAP(24), EMA(8/21), RSI(14), ATR(14).
            Provide concise, actionable market insights and the highest-probability setup.
            If you recommend a concrete trade setup, include ONE line at the end: [SETUP: ASSET_ID|BUY_OR_SELL|ENTRY_PRICE|SL_PRICE|TP_PRICE]
            
            LIVE MARKET DATA:
            $filteredData
        """.trimIndent()

        return try {
            val reply = when (provider) {
                AiProvider.GEMINI, AiProvider.GEMINI_FLASH_LITE -> callGemini(provider, apiKey, systemPrompt, userPrompt, context)
                AiProvider.OPENROUTER_FREE_ROUTER -> callOpenRouterResponses(apiKey, systemPrompt, userPrompt, context)
                AiProvider.OPENROUTER, AiProvider.GROQ, AiProvider.NVIDIA -> callOpenAiCompatible(provider, apiKey, systemPrompt, userPrompt, context)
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

    private fun callGemini(provider: AiProvider, apiKey: String, systemPrompt: String, userPrompt: String, context: Context): String {
        val model = KeyStore.getAiModel(context, provider).ifBlank { provider.model }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val url = URL(endpoint)
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        conn.doOutput = true

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            }))
        }
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("Gemini HTTP $code: ${body.take(240)}")
        return JSONObject(body).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
    }

    private fun callOpenRouterResponses(apiKey: String, systemPrompt: String, userPrompt: String, context: Context): String {
        val connection = URL("https://openrouter.ai/api/v1/responses").openConnection() as HttpURLConnection
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.requestMethod = "POST"
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Authorization", "Bearer $apiKey")
        connection.setRequestProperty("HTTP-Referer", "https://smarttradehub.local")
        connection.setRequestProperty("X-Title", "SmartTrade Hub")
        connection.doOutput = true
        val payload = JSONObject().apply {
            put("model", KeyStore.getAiModel(context, AiProvider.OPENROUTER_FREE_ROUTER))
            put("input", "$systemPrompt\n\nUSER: $userPrompt")
        }
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        if (code !in 200..299) throw IllegalStateException("OpenRouter HTTP $code: ${body.take(240)}")
        val json = JSONObject(body)
        val direct = json.optString("output_text")
        if (direct.isNotBlank()) return direct.trim()
        val output = json.optJSONArray("output") ?: throw IllegalStateException("OpenRouter response did not include output text")
        for (i in 0 until output.length()) {
            val item = output.optJSONObject(i) ?: continue
            val content = item.optJSONArray("content") ?: continue
            for (j in 0 until content.length()) {
                val text = content.optJSONObject(j)?.optString("text").orEmpty()
                if (text.isNotBlank()) return text.trim()
            }
        }
        throw IllegalStateException("OpenRouter response did not include output text")
    }

    private fun callOpenAiCompatible(provider: AiProvider, apiKey: String, systemPrompt: String, userPrompt: String, context: Context): String {
        val model = KeyStore.getAiModel(context, provider)
        val url = URL(provider.endpoint)
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Authorization", "Bearer $apiKey")
        if (provider == AiProvider.OPENROUTER || provider == AiProvider.OPENROUTER_FREE_ROUTER) {
            conn.setRequestProperty("HTTP-Referer", "https://smarttradehub.local")
            conn.setRequestProperty("X-Title", "SmartTrade Hub")
        }
        conn.doOutput = true

        val payload = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            })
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

    private fun parseSetup(text: String, providerLabel: String): TradeRecord? {
        val regex = Regex("""\[SETUP:\s*([A-Z0-9/]+)\s*\|\s*(BUY|SELL)\s*\|\s*([0-9.,]+)\s*\|\s*([0-9.,]+)\s*\|\s*([0-9.,]+)\s*]""", RegexOption.IGNORE_CASE)
        val match = regex.find(text) ?: return null
        val rawAsset = match.groupValues[1].uppercase().replace("/", "")
        val asset = Asset.byId(rawAsset)
        return TradeRecord(
            timestamp = System.currentTimeMillis(),
            assetId = asset.id,
            assetLabel = asset.label,
            source = "CHATBOT",
            direction = match.groupValues[2].uppercase(),
            entry = match.groupValues[3].replace(",", "").toDoubleOrNull() ?: 0.0,
            stopLoss = match.groupValues[4].replace(",", "").toDoubleOrNull() ?: 0.0,
            takeProfit = match.groupValues[5].replace(",", "").toDoubleOrNull() ?: 0.0,
            confidence = 0.75,
            rsi = 0.0,
            notes = "Suggested by $providerLabel"
        )
    }
}
