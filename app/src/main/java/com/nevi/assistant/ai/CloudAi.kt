package com.nevi.assistant.ai

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore

enum class AiProvider(val label: String) {
    GEMINI("Gemini"),
    GROQ("Groq")
}

data class AiTurn(val role: String, val text: String)

object ApiKeyVault {
    private const val PREFS = "nevi_secure_api_keys"
    private const val KEY_ALIAS = "nevi_api_key_aes_gcm"
    private const val PROVIDER_PREFS = "nevi_preferences"
    private const val PROVIDER_KEY = "ai_provider"

    fun getProvider(context: Context): AiProvider {
        val value = context.getSharedPreferences(PROVIDER_PREFS, Context.MODE_PRIVATE)
            .getString(PROVIDER_KEY, AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
        return runCatching { AiProvider.valueOf(value) }.getOrDefault(AiProvider.GEMINI)
    }

    fun setProvider(context: Context, provider: AiProvider) {
        context.getSharedPreferences(PROVIDER_PREFS, Context.MODE_PRIVATE).edit()
            .putString(PROVIDER_KEY, provider.name).apply()
    }

    fun getVoice(context: Context): String =
        context.getSharedPreferences(PROVIDER_PREFS, Context.MODE_PRIVATE)
            .getString("voice_name", "Aoede") ?: "Aoede"

    fun setVoice(context: Context, voice: String) {
        val allowed = setOf("Aoede", "Leda", "Kore", "Zephyr")
        if (voice in allowed) context.getSharedPreferences(PROVIDER_PREFS, Context.MODE_PRIVATE)
            .edit().putString("voice_name", voice).apply()
    }

    fun getMode(context: Context): String =
        context.getSharedPreferences(PROVIDER_PREFS, Context.MODE_PRIVATE)
            .getString("personality_mode", "স্বাভাবিক") ?: "স্বাভাবিক"

    fun setMode(context: Context, mode: String) {
        val allowed = setOf("স্বাভাবিক", "হাসিখুশি", "অভিমানী", "রাগী", "শিক্ষক")
        if (mode in allowed) context.getSharedPreferences(PROVIDER_PREFS, Context.MODE_PRIVATE)
            .edit().putString("personality_mode", mode).apply()
    }

    fun hasKey(context: Context, provider: AiProvider): Boolean =
        !getKey(context, provider).isNullOrBlank()

    @Synchronized
    fun saveKey(context: Context, provider: AiProvider, rawKey: String) {
        val clean = rawKey.trim()
        if (clean.isEmpty()) return
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        val combined = cipher.iv + encrypted
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(provider.name, Base64.encodeToString(combined, Base64.NO_WRAP))
            .apply()
    }

    @Synchronized
    fun getKey(context: Context, provider: AiProvider): String? {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(provider.name, null) ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = combined.copyOfRange(0, 12)
            val ciphertext = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    fun deleteKey(context: Context, provider: AiProvider) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(provider.name).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}

object AiClient {
    suspend fun answer(context: Context, provider: AiProvider, turns: List<AiTurn>): String =
        withContext(Dispatchers.IO) {
            if (turns.isEmpty()) throw IllegalArgumentException("বার্তা খালি")
            val backup = if (provider == AiProvider.GEMINI) AiProvider.GROQ else AiProvider.GEMINI
            val key = ApiKeyVault.getKey(context, provider)
            val backupKey = ApiKeyVault.getKey(context, backup)
            if (key.isNullOrBlank()) {
                if (backupKey.isNullOrBlank()) {
                    throw IllegalStateException("Gemini ও Groq—কোনো API Key-ই সংরক্ষিত নেই")
                }
                val backupOnlyAnswer = when (backup) {
                    AiProvider.GEMINI -> gemini(backupKey, turns, ApiKeyVault.getMode(context))
                    AiProvider.GROQ -> groq(backupKey, turns, ApiKeyVault.getMode(context))
                }
                return@withContext "〔${backup.label} fallback〕\n$backupOnlyAnswer"
            }
            try {
                when (provider) {
                    AiProvider.GEMINI -> gemini(key, turns, ApiKeyVault.getMode(context))
                    AiProvider.GROQ -> groq(key, turns, ApiKeyVault.getMode(context))
                }
            } catch (primaryError: Exception) {
                if (backupKey.isNullOrBlank()) {
                    throw IllegalStateException(
                        "${provider.label} ব্যর্থ হয়েছে এবং ${backup.label} API Key সংরক্ষিত নেই: ${primaryError.message}",
                        primaryError
                    )
                }
                try {
                    val fallbackAnswer = when (backup) {
                        AiProvider.GEMINI -> gemini(backupKey, turns, ApiKeyVault.getMode(context))
                        AiProvider.GROQ -> groq(backupKey, turns, ApiKeyVault.getMode(context))
                    }
                    "〔${backup.label} fallback〕\n$fallbackAnswer"
                } catch (backupError: Exception) {
                    throw IllegalStateException(
                        "Gemini ও Groq—দুই সংযোগই ব্যর্থ। Primary: ${primaryError.message}; Backup: ${backupError.message}",
                        backupError
                    )
                }
            }
        }

    private fun gemini(key: String, turns: List<AiTurn>, mode: String): String {
        val contents = JSONArray()
        turns.forEach { turn ->
            val role = if (turn.role == "assistant") "model" else "user"
            contents.put(JSONObject().put("role", role).put(
                "parts", JSONArray().put(JSONObject().put("text", turn.text.take(5000)))
            ))
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put(
                "parts", JSONArray().put(JSONObject().put(
                    "text", "তুমি NEVI, একটি সহায়ক AI সহকারী। উত্তর বাংলায় স্পষ্ট, নিরাপদ ও নির্ভুল দাও। ব্যক্তিত্বের ধরন: $mode। এই ভঙ্গি বজায় রাখো, তবে সম্মানজনক ও শান্ত থাকো।"
                ))
            ))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 2048))
        val response = post(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent",
            body,
            mapOf("x-goog-api-key" to key)
        )
        val parts = response.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
        val text = buildString {
            if (parts != null) for (i in 0 until parts.length()) {
                append(parts.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
        return text.ifBlank { throw IllegalStateException("Gemini কোনো টেক্সট উত্তর দেয়নি") }
    }

    private fun groq(key: String, turns: List<AiTurn>, mode: String): String {
        val messages = JSONArray().put(JSONObject()
            .put("role", "system")
            .put("content", "You are NEVI, a helpful assistant. Reply clearly and safely, preferably in Bangla. Personality mode: $mode. Keep the tone respectful and calm."))
        turns.forEach { turn ->
            messages.put(JSONObject()
                .put("role", if (turn.role == "assistant") "assistant" else "user")
                .put("content", turn.text.take(5000)))
        }
        val body = JSONObject()
            .put("model", "openai/gpt-oss-120b")
            .put("messages", messages)
            .put("max_completion_tokens", 2048)
        val response = post(
            "https://api.groq.com/openai/v1/chat/completions",
            body,
            mapOf("Authorization" to "Bearer $key")
        )
        val text = response.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content").orEmpty().trim()
        return text.ifBlank { throw IllegalStateException("Groq কোনো টেক্সট উত্তর দেয়নি") }
    }

    private fun post(url: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IllegalStateException("API error HTTP $code: ${message?.takeIf { it.isNotBlank() } ?: raw.take(240)}")
            }
            return JSONObject(raw)
        } finally {
            connection.disconnect()
        }
    }
}
