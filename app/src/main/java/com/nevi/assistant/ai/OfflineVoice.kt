package com.nevi.assistant.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

object OfflineVoice {
    @Volatile private var engine: TextToSpeech? = null
    @Volatile private var offlineVoice: Voice? = null
    @Volatile var status: String = "অফলাইন বাংলা ভয়েস পরীক্ষা হচ্ছে"
        private set

    @Synchronized
    fun initialize(context: Context) {
        if (engine != null) return
        engine = TextToSpeech(context.applicationContext) { result ->
            val tts = engine
            if (result != TextToSpeech.SUCCESS || tts == null) {
                status = "ডিভাইসের TTS ইঞ্জিন চালু হয়নি"
                return@TextToSpeech
            }
            val candidates = tts.voices.orEmpty()
                .filter { it.locale.language == "bn" && !it.isNetworkConnectionRequired }
                .sortedByDescending { it.locale.country.equals("BD", ignoreCase = true) }
            val selected = candidates.firstOrNull()
            offlineVoice = selected
            if (selected != null) {
                tts.voice = selected
                tts.setSpeechRate(1.0f)
                status = "অফলাইন বাংলা ভয়েস প্রস্তুত"
            } else {
                status = "অফলাইন বাংলা TTS ভয়েস ইনস্টল নেই"
            }
        }
    }

    fun speak(text: String) {
        val tts = engine ?: return
        if (offlineVoice == null || text.isBlank()) return
        tts.speak(text.take(1800), TextToSpeech.QUEUE_FLUSH, null, "nevi-answer")
    }

    fun stop() {
        engine?.stop()
    }

    @Synchronized
    fun shutdown() {
        engine?.stop()
        engine?.shutdown()
        engine = null
        offlineVoice = null
    }
}
