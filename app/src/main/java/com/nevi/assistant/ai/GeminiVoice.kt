package com.nevi.assistant.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Gemini-generated Bangla speech. No Android system TTS is used.
 * Gemini 3.8 Flash TTS returns 24 kHz mono PCM audio.
 */
object GeminiVoice {
    private const val MODEL = "gemini-3.8-flash-tts"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"

    suspend fun speak(context: Context, text: String, voice: String = "Aoede") {
        if (text.isBlank()) return
        val key = ApiKeyVault.getKey(context, AiProvider.GEMINI)
            ?: throw IllegalStateException("Gemini API Key প্রয়োজন—Gemini voice চালু করা যায়নি")
        val pcm = withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put(
                    "parts", JSONArray().put(JSONObject().put(
                        "text", "Speak naturally in Bangla (Bangladesh), with a warm, clear, conversational female voice. Read only this response, without adding extra words:\\n\\n" + text.take(2200)
                    ))
                )))
                .put("generationConfig", JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put("speechConfig", JSONObject().put(
                        "voiceConfig", JSONObject().put(
                            "prebuiltVoiceConfig", JSONObject().put("voiceName", voice)
                        )
                    )))
            val connection = (URL(BASE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 60000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", key)
            }
            try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val message = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull()
                    throw IllegalStateException("Gemini Voice HTTP $code: ${message?.takeIf { it.isNotBlank() } ?: raw.take(180)}")
                }
                val parts = JSONObject(raw).optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                var encoded: String? = null
                if (parts != null) for (i in 0 until parts.length()) {
                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData")
                    if (inline != null) {
                        encoded = inline.optString("data").takeIf { it.isNotBlank() }
                        if (encoded != null) break
                    }
                }
                Base64.decode(encoded ?: throw IllegalStateException("Gemini Voice অডিও দেয়নি"), Base64.DEFAULT)
            } finally {
                connection.disconnect()
            }
        }
        playPcm(pcm)
    }

    private suspend fun playPcm(pcm: ByteArray) = withContext(Dispatchers.IO) {
        val minBuffer = AudioTrack.getMinBufferSize(
            24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(24000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build())
            .setBufferSizeInBytes(maxOf(minBuffer, pcm.size))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            while (track.playbackHeadPosition.toLong() * 2L < pcm.size && track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                Thread.sleep(30)
            }
        } finally {
            track.stop()
            track.release()
        }
    }
}
