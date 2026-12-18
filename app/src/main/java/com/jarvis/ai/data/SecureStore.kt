package com.jarvis.ai.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** API keys aur settings Android Keystore se encrypted SharedPreferences mein save hoti hain. */
class SecureStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "jarvis_secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private fun str(key: String, def: String) = prefs.getString(key, def) ?: def
    private fun put(key: String, v: String) = prefs.edit().putString(key, v.trim()).apply()

    var geminiKey: String get() = str("gemini_key", ""); set(v) = put("gemini_key", v)
    var openaiKey: String get() = str("openai_key", ""); set(v) = put("openai_key", v)
    var geminiModel: String get() = str("gemini_model", "gemini-2.5-flash"); set(v) = put("gemini_model", v)
    var openaiModel: String get() = str("openai_model", "gpt-4o-mini"); set(v) = put("openai_model", v)
    var nickname: String get() = str("nickname", "jaan"); set(v) = put("nickname", v)
    var mode: String get() = str("mode", "AUTO"); set(v) = put("mode", v) // AUTO | GEMINI | OPENAI
    var speed: Float
        get() = prefs.getFloat("speed", 1.0f)
        set(v) = prefs.edit().putFloat("speed", v).apply()
}
