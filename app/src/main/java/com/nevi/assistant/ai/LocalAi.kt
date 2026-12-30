package com.nevi.assistant.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object LocalAi {
    const val MODEL_ASSET = "nevi-qwen3-0.6b-q4_k_m.gguf"
    const val MODEL_SIZE_BYTES = 484_220_288L

    @Volatile
    var isReady: Boolean = false
        private set

    init {
        System.loadLibrary("nevi_local_ai")
    }

    private external fun nativeLoad(path: String): Boolean
    private external fun nativeGenerate(prompt: String): String
    private external fun nativeRelease()

    suspend fun prepare(context: Context): String = withContext(Dispatchers.IO) {
        val model = File(context.filesDir, MODEL_ASSET)
        if (!model.exists() || model.length() < MODEL_SIZE_BYTES) {
            val available = context.filesDir.usableSpace
            if (available < MODEL_SIZE_BYTES + 100_000_000L) {
                return@withContext "স্টোরেজ কম: লোকাল মডেলের জন্য অন্তত ৫৮৫ MB খালি জায়গা প্রয়োজন।"
            }
            val temp = File(context.filesDir, "$MODEL_ASSET.tmp")
            context.assets.open(MODEL_ASSET).use { input ->
                temp.outputStream().buffered().use { output -> input.copyTo(output) }
            }
            if (model.exists()) model.delete()
            if (!temp.renameTo(model)) {
                temp.delete()
                return@withContext "মডেল ফাইল প্রস্তুত করা যায়নি।"
            }
        }
        isReady = nativeLoad(model.absolutePath)
        if (isReady) "লোকাল AI প্রস্তুত • অফলাইন ব্যবহার করা যাবে"
        else "লোকাল মডেল লোড হয়নি। ডিভাইসের মেমোরি বা মডেল ফাইল পরীক্ষা করুন।"
    }

    suspend fun answer(userText: String): String = withContext(Dispatchers.IO) {
        if (!isReady) return@withContext "লোকাল AI এখনো প্রস্তুত নয়। সেটিংসে মডেলের অবস্থা দেখুন।"
        val prompt = """<|im_start|>system
তুমি NEVI, একটি সহায়ক AI সহকারী। ব্যবহারকারীকে বাংলায় সংক্ষিপ্ত, স্পষ্ট ও নির্ভুল উত্তর দাও। জানা না থাকলে তা স্বীকার করো।<|im_end|>
<|im_start|>user
${userText.take(1200)}<|im_end|>
<|im_start|>assistant
"""
        nativeGenerate(prompt).trim()
    }

    fun release() {
        if (isReady) nativeRelease()
        isReady = false
    }
}
