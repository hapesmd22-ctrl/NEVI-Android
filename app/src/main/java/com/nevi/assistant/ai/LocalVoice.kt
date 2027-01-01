package com.nevi.assistant.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Uses Android's installed Text-to-Speech engine. No extra Gemini audio
 * endpoint or live socket is needed to speak an already generated answer.
 */
object LocalVoice {
    suspend fun speak(context: Context, text: String) = withContext(Dispatchers.Main.immediate) {
        if (text.isBlank()) return@withContext
        suspendCancellableCoroutine<Unit> { continuation ->
            var engine: TextToSpeech? = null
            val utteranceId = "nevi-" + UUID.randomUUID().toString()
            val tts = TextToSpeech(context.applicationContext) { result ->
                val speaker = engine
                if (result != TextToSpeech.SUCCESS || speaker == null) {
                    if (continuation.isActive) continuation.resumeWithException(
                        IllegalStateException("Android TTS engine প্রস্তুত হয়নি")
                    )
                    speaker?.shutdown()
                    return@TextToSpeech
                }

                val languageResult = speaker.setLanguage(Locale("bn", "BD"))
                if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                    languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    val fallback = speaker.setLanguage(Locale("bn", "IN"))
                    if (fallback == TextToSpeech.LANG_MISSING_DATA ||
                        fallback == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        speaker.language = Locale.getDefault()
                    }
                }
                speaker.setSpeechRate(0.96f)
                speaker.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) {
                        if (id == utteranceId && continuation.isActive) continuation.resume(Unit)
                        speaker.shutdown()
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId && continuation.isActive) {
                            continuation.resumeWithException(IllegalStateException("TTS অডিও তৈরি করতে পারেনি"))
                        }
                        speaker.shutdown()
                    }
                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && continuation.isActive) {
                            continuation.resumeWithException(IllegalStateException("TTS ত্রুটি: $errorCode"))
                        }
                        speaker.shutdown()
                    }
                })
                val queued = speaker.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                if (queued == TextToSpeech.ERROR) {
                    if (continuation.isActive) continuation.resumeWithException(
                        IllegalStateException("TTS কথা বলা শুরু করতে পারেনি")
                    )
                    speaker.shutdown()
                }
            }
            engine = tts
            continuation.invokeOnCancellation { tts.stop(); tts.shutdown() }
        }
    }
}
