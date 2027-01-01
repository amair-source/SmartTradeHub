package com.smarttradehub.app

import android.content.Context
import android.content.SharedPreferences

object KeyStore {
    private const val PREFS_NAME = "smarttradehub_secure_keys"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun splitKeys(raw: String): List<String> =
        raw.split(",").map { it.trim() }.filter { it.isNotBlank() }

    fun setTwelveDataKeys(context: Context, keys: String) =
        prefs(context).edit().putString("twelve_data_keys", keys).commit()

    fun getTwelveDataKeys(context: Context): String =
        prefs(context).getString("twelve_data_keys", "") ?: ""

    /**
     * Returns all configured TwelveData keys in rotation order, starting with the
     * next key, and advances the rotation index once. Callers can try each key in
     * order when one is rate-limited or rejected.
     */
    fun getTwelveDataKeyCandidates(context: Context): List<String> {
        val keyList = splitKeys(getTwelveDataKeys(context))
        if (keyList.isEmpty()) return emptyList()
        val prefs = prefs(context)
        val index = prefs.getInt("twelve_data_index", 0)
        val start = ((index % keyList.size) + keyList.size) % keyList.size
        prefs.edit().putInt("twelve_data_index", (start + 1) % keyList.size).apply()
        return keyList.drop(start) + keyList.take(start)
    }

    fun getTwelveDataKey(context: Context): String =
        getTwelveDataKeyCandidates(context).firstOrNull() ?: ""

    fun setAiKeys(context: Context, provider: AiProvider, keys: String) =
        prefs(context).edit().putString("ai_keys_${provider.name}", keys).commit()

    fun getAiKeys(context: Context, provider: AiProvider): String =
        prefs(context).getString("ai_keys_${provider.name}", "") ?: ""

    /** True when at least one key is configured. Does not rotate the key index. */
    fun hasAiKeys(context: Context, provider: AiProvider): Boolean =
        splitKeys(getAiKeys(context, provider)).isNotEmpty()

    fun getAiKey(context: Context, provider: AiProvider): String {
        val keyList = splitKeys(getAiKeys(context, provider))
        if (keyList.isEmpty()) return ""
        val prefs = prefs(context)
        val index = prefs.getInt("ai_keys_index_${provider.name}", 0)
        val key = keyList[index % keyList.size]
        prefs.edit().putInt("ai_keys_index_${provider.name}", (index + 1) % keyList.size).apply()
        return key
    }

    /** Raw user override as typed in the UI. Empty means "use the provider default". */
    fun getAiModelOverride(context: Context, provider: AiProvider): String =
        (prefs(context).getString("ai_model_${provider.name}", "") ?: "").trim()

    fun setAiModel(context: Context, provider: AiProvider, model: String) =
        prefs(context).edit().putString("ai_model_${provider.name}", model.trim()).commit()

    /** Effective model used for API calls; falls back to the provider default. */
    fun getAiModel(context: Context, provider: AiProvider): String =
        getAiModelOverride(context, provider).ifBlank { provider.model }

    fun setSelectedProvider(context: Context, provider: AiProvider) =
        prefs(context).edit().putString("selected_provider", provider.name).commit()

    fun getSelectedProvider(context: Context): AiProvider {
        val name = prefs(context).getString("selected_provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
        return try { AiProvider.valueOf(name) } catch (e: Exception) { AiProvider.GEMINI }
    }
}
