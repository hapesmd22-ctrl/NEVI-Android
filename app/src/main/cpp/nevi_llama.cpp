#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <mutex>
#include <string>
#include <vector>
#include "llama.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "NEVI-LOCAL-AI", __VA_ARGS__)

static std::mutex g_mutex;
static llama_model *g_model = nullptr;
static llama_context *g_context = nullptr;
static llama_sampler *g_sampler = nullptr;

static void release_model() {
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_context) { llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_nevi_assistant_ai_LocalAi_nativeLoad(JNIEnv *env, jobject, jstring jpath) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    mp.use_mmap = true;
    g_model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!g_model) {
        LOGE("Unable to load local GGUF model");
        return JNI_FALSE;
    }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 1024;
    cp.n_batch = 256;
    cp.n_ubatch = 128;
    cp.n_threads = 4;
    cp.n_threads_batch = 4;
    g_context = llama_init_from_model(g_model, cp);
    if (!g_context) {
        LOGE("Unable to initialize inference context");
        release_model();
        return JNI_FALSE;
    }
    auto sp = llama_sampler_chain_default_params();
    g_sampler = llama_sampler_chain_init(sp);
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_k(30));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_p(0.85f, 1));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_dist(42));
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nevi_assistant_ai_LocalAi_nativeGenerate(JNIEnv *env, jobject, jstring jprompt) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_context || !g_sampler) return env->NewStringUTF("লোকাল AI এখনো প্রস্তুত নয়।");
    const char *raw = env->GetStringUTFChars(jprompt, nullptr);
    std::string prompt(raw);
    env->ReleaseStringUTFChars(jprompt, raw);

    const auto *vocab = llama_model_get_vocab(g_model);
    std::vector<llama_token> tokens(std::max<size_t>(prompt.size() + 32, 256));
    int32_t n = llama_tokenize(vocab, prompt.c_str(), (int32_t)prompt.size(),
                               tokens.data(), (int32_t)tokens.size(), true, true);
    if (n < 0) {
        tokens.resize((size_t)(-n));
        n = llama_tokenize(vocab, prompt.c_str(), (int32_t)prompt.size(),
                           tokens.data(), (int32_t)tokens.size(), true, true);
    }
    if (n <= 0 || n >= 1000) return env->NewStringUTF("প্রশ্নটি অনেক বড়। সংক্ষিপ্ত করে আবার লিখুন।");
    tokens.resize((size_t)n);

    llama_memory_clear(llama_get_memory(g_context), true);
    llama_sampler_reset(g_sampler);
    llama_batch batch = llama_batch_init((int32_t)tokens.size() + 1, 0, 1);
    batch.n_tokens = (int32_t)tokens.size();
    for (int32_t i = 0; i < n; ++i) {
        batch.token[i] = tokens[(size_t)i];
        batch.pos[i] = i;
        batch.n_seq_id[i] = 1;
        batch.seq_id[i][0] = 0;
        batch.logits[i] = (i == n - 1);
    }
    if (llama_decode(g_context, batch) != 0) {
        llama_batch_free(batch);
        return env->NewStringUTF("মডেল উত্তর তৈরি করতে পারেনি। আবার চেষ্টা করুন।");
    }

    std::string output;
    const int max_new_tokens = 160;
    char piece[512];
    for (int i = 0; i < max_new_tokens; ++i) {
        llama_token token = llama_sampler_sample(g_sampler, g_context, -1);
        llama_sampler_accept(g_sampler, token);
        if (llama_vocab_is_eog(vocab, token)) break;
        int piece_len = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
        if (piece_len > 0) output.append(piece, (size_t)piece_len);
        if (token == LLAMA_TOKEN_NULL) break;
        batch.n_tokens = 1;
        batch.token[0] = token;
        batch.pos[0] = n + i;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = true;
        if (llama_decode(g_context, batch) != 0) break;
    }
    llama_batch_free(batch);
    if (output.empty()) output = "এই প্রশ্নে উত্তর তৈরি করা যায়নি। অন্যভাবে জিজ্ঞেস করুন।";
    return env->NewStringUTF(output.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_nevi_assistant_ai_LocalAi_nativeRelease(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
    llama_backend_free();
}
