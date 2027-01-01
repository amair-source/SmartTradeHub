package com.smarttradehub.app

import android.content.Context
import android.content.SharedPreferences

object KeyStore {
    private const val PREFS_NAME = "smarttradehub_secure_keys"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun setTwelveDataKeys(context: Context, keys: String) =
        prefs(context).edit().putString("twelve_data_keys", keys).commit()

    fun getTwelveDataKeys(context: Context): String =
        prefs(context).getString("twelve_data_keys", "") ?: ""

    fun getTwelveDataKey(context: Context): String {
        val keys = prefs(context).getString("twelve_data_keys", "") ?: ""
        if (keys.isBlank()) return ""
        val keyList = keys.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val index = prefs(context).getInt("twelve_data_index", 0)
        val key = keyList[index % keyList.size]
        prefs(context).edit().putInt("twelve_data_index", (index + 1) % keyList.size).commit()
        return key
    }

    fun setAiKeys(context: Context, provider: AiProvider, keys: String) =
        prefs(context).edit().putString("ai_keys_${provider.name}", keys).commit()

    fun getAiKeys(context: Context, provider: AiProvider): String =
        prefs(context).getString("ai_keys_${provider.name}", "") ?: ""

    fun getAiKey(context: Context, provider: AiProvider): String {
        val keys = prefs(context).getString("ai_keys_${provider.name}", "") ?: ""
        if (keys.isBlank()) return ""
        val keyList = keys.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val index = prefs(context).getInt("ai_keys_index_${provider.name}", 0)
        val key = keyList[index % keyList.size]
        prefs(context).edit().putInt("ai_keys_index_${provider.name}", (index + 1) % keyList.size).commit()
        return key
    }

    fun setAiModel(context: Context, provider: AiProvider, model: String) =
        prefs(context).edit().putString("ai_model_${provider.name}", model).commit()

    fun getAiModel(context: Context, provider: AiProvider): String =
        prefs(context).getString("ai_model_${provider.name}", "") ?: provider.model

    fun setSelectedProvider(context: Context, provider: AiProvider) =
        prefs(context).edit().putString("selected_provider", provider.name).commit()

    fun getSelectedProvider(context: Context): AiProvider {
        val name = prefs(context).getString("selected_provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
        return try { AiProvider.valueOf(name) } catch (e: Exception) { AiProvider.GEMINI }
    }
}
