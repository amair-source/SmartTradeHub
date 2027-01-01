content = '''package com.smarttradehub.app

import android.content.Context
import android.content.SharedPreferences

object KeyStore {
    private const val PREFS_NAME = "smarttradehub_secure_keys"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getAiKey(context: Context, provider: AiProvider): String {
        val keysString = prefs(context).getString("ai_keys_${provider.name}", "") ?: ""
        if (keysString.isBlank()) return ""
        val keys = keysString.split(",").filter { it.isNotBlank() }
        if (keys.isEmpty()) return ""

        val indexKey = "ai_key_index_${provider.name}"
        val currentIndex = prefs(context).getInt(indexKey, 0)
        val nextIndex = (currentIndex + 1) % keys.size
        prefs(context).edit().putInt(indexKey, nextIndex).apply()

        return keys[currentIndex % keys.size].trim()
    }

    fun setAiKeys(context: Context, provider: AiProvider, keys: String) =
        prefs(context).edit().putString("ai_keys_${provider.name}", keys).apply()

    fun getAiKeys(context: Context, provider: AiProvider): String =
        prefs(context).getString("ai_keys_${provider.name}", "") ?: ""

    fun setTwelveDataKeys(context: Context, keys: String) =
        prefs(context).edit().putString("twelve_data_keys", keys).apply()

    fun getTwelveDataKey(context: Context): String {
        val keysString = prefs(context).getString("twelve_data_keys", "") ?: ""
        if (keysString.isBlank()) return ""
        val keys = keysString.split(",").filter { it.isNotBlank() }
        val indexKey = "twelve_data_key_index"
        val currentIndex = prefs(context).getInt(indexKey, 0)
        val nextIndex = (currentIndex + 1) % keys.size
        prefs(context).edit().putInt(indexKey, nextIndex).apply()
        return keys[currentIndex % keys.size].trim()
    }

    fun setTwelveDataKey(context: Context, key: String) =
        prefs(context).edit().putString("twelve_data_keys", key).apply()

    fun getAiModel(context: Context, provider: AiProvider): String =
        prefs(context).getString("ai_model_${provider.name}", "") ?: provider.model

    fun setAiModel(context: Context, provider: AiProvider, model: String) =
        prefs(context).edit().putString("ai_model_${provider.name}", model).apply()

    fun setSelectedProvider(context: Context, provider: AiProvider) =
        prefs(context).edit().putString("selected_provider", provider.name).apply()

    fun getSelectedProvider(context: Context): AiProvider {
        val name = prefs(context).getString("selected_provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
        return try { AiProvider.valueOf(name) } catch (e: Exception) { AiProvider.GEMINI }
    }
}
'''

with open('/data/user/0/ai.antigem/files/home/AndroidProjects/SmartTradeHub/app/src/main/java/com/smarttradehub/app/KeyStore.kt', 'w') as f:
    f.write(content)
