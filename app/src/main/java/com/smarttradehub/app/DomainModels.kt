package com.smarttradehub.app

enum class Asset(val id: String, val label: String, val source: String, val tdSymbol: String, val binanceSymbol: String, val priceDecimals: Int) {
    BTCUSDT("BTCUSDT", "BTC/USDT", "BINANCE", "", "BTCUSDT", 2),
    XAUUSD("XAUUSD", "XAU/USD", "TWELVEDATA", "XAU/USD", "", 2),
    EURUSD("EURUSD", "EUR/USD", "TWELVEDATA", "EUR/USD", "", 5);

    companion object {
        fun byId(id: String): Asset = values().firstOrNull { it.id == id } ?: BTCUSDT
    }
}

enum class AiProvider(val label: String, val endpoint: String, val model: String) {
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash-lite:generateContent", "gemini-1.5-flash-lite"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1/chat/completions", "meta-llama/llama3-8b-instruct-free"),
    GROQ("Groq", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile"),
    NVIDIA("NVIDIA", "https://integrate.api.nvidia.com/v1/chat/completions", "meta/llama-3.1-405b-instruct"),
    GEMINI_FLASH_LITE("Gemini Flash Lite", "https://api.gemini.com/flash/lite/generate", "gemini-3.1-flash-lite"),
    OPENROUTER_FREE_ROUTER("OpenRouter Free Router", "https://openrouter.ai/api/v1/responses", "openrouter/free")
}

data class TradeRecord(
    val id: Long = 0,
    val assetId: String,
    val assetLabel: String,
    val source: String,
    val direction: String,
    val entry: Double,
    val stopLoss: Double,
    val takeProfit: Double,
    val confidence: Double,
    val rsi: Double,
    val notes: String,
    val timestamp: Long
)
