package com.smarttradehub.app

import android.content.Context
import android.content.SharedPreferences

object AppSettings {
    private const val FILE = "smarttrade_settings"
    private const val SCANNER_FILE = "scanner"

    fun settings(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun scanner(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(SCANNER_FILE, Context.MODE_PRIVATE)

    fun twelveDataKey(context: Context): String = settings(context).getString("key_twelvedata", "") ?: ""
    fun geminiKey(context: Context): String = settings(context).getString("key_gemini", "") ?: ""
    fun groqKey(context: Context): String = settings(context).getString("key_groq", "") ?: ""
    fun openRouterKey(context: Context): String = settings(context).getString("key_openrouter", "") ?: ""
    fun nvidiaKey(context: Context): String = settings(context).getString("key_nvidia", "") ?: ""

    fun provider(context: Context): String = settings(context).getString("ai_provider", "gemini") ?: "gemini"
    fun model(context: Context): String = settings(context).getString("ai_model", "") ?: ""

    fun enabledAssets(context: Context): Set<String> =
        settings(context).getStringSet("enabled_assets", setOf("BTCUSDT", "XAUUSD", "EURUSD")) ?: setOf("BTCUSDT", "XAUUSD", "EURUSD")

    fun setEnabledAssets(context: Context, assets: Set<String>) {
        settings(context).edit().putStringSet("enabled_assets", assets).apply()
    }

    fun saveKeys(context: Context, twelveData: String, gemini: String, groq: String, openRouter: String, nvidia: String) {
        settings(context).edit()
            .putString("key_twelvedata", twelveData.trim())
            .putString("key_gemini", gemini.trim())
            .putString("key_groq", groq.trim())
            .putString("key_openrouter", openRouter.trim())
            .putString("key_nvidia", nvidia.trim())
            .apply()
    }

    fun saveProvider(context: Context, provider: String, model: String) {
        settings(context).edit().putString("ai_provider", provider).putString("ai_model", model.trim()).apply()
    }
}
