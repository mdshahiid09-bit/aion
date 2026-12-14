#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <cmath>
#include <cstring>
#include <mutex>
#include <random>
#include <string>
#include <vector>
#include <algorithm>
#include "llama.h"

#define LOG_TAG "AionLlamaJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
    std::mutex g_mutex;
    llama_model * g_model = nullptr;
    llama_context * g_ctx = nullptr;
    std::atomic<bool> g_stop_requested{false};
    bool g_backend_initialized = false;

    void ensure_backend() {
        if (!g_backend_initialized) {
            llama_backend_init();
            g_backend_initialized = true;
        }
    }

    void unload_locked() {
        if (g_ctx != nullptr) {
            llama_free(g_ctx);
            g_ctx = nullptr;
        }
        if (g_model != nullptr) {
            llama_free_model(g_model);
            g_model = nullptr;
        }
    }

    llama_token sample_token(const float * logits, int n_vocab, float temperature, float top_p,
                             const std::vector<llama_token> & recent_tokens, float repeat_penalty,
                             std::mt19937 & rng) {
        std::vector<std::pair<float, llama_token>> candidates;
        candidates.reserve(n_vocab);

        for (int i = 0; i < n_vocab; ++i) {
            float logit = logits[i];
            if (repeat_penalty > 1.0f) {
                for (llama_token rt : recent_tokens) {
                    if (rt == i) {
                        logit = (logit > 0.0f) ? (logit / repeat_penalty) : (logit * repeat_penalty);
                        break;
                    }
                }
            }
            candidates.emplace_back(logit, static_cast<llama_token>(i));
        }

        if (temperature <= 0.05f) {
            auto best = std::max_element(candidates.begin(), candidates.end(),
                [](const auto & a, const auto & b) { return a.first < b.first; });
            return best->second;
        }

        const int top_k = std::min(40, n_vocab);
        std::partial_sort(candidates.begin(), candidates.begin() + top_k, candidates.end(),
            [](const auto & a, const auto & b) { return a.first > b.first; });
        candidates.resize(top_k);

        float max_l = candidates[0].first;
        float sum_p = 0.0f;
        std::vector<float> probs(top_k);
        for (int i = 0; i < top_k; ++i) {
            probs[i] = std::exp((candidates[i].first - max_l) / temperature);
            sum_p += probs[i];
        }

        float cum = 0.0f;
        int cutoff = top_k;
        for (int i = 0; i < top_k; ++i) {
            probs[i] /= sum_p;
            cum += probs[i];
            if (cum >= top_p) {
                cutoff = i + 1;
                break;
            }
        }
        probs.resize(cutoff);

        std::discrete_distribution<int> dist(probs.begin(), probs.end());
        return candidates[dist(rng)].second;
    }
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_aion_assistant_core_ai_LlamaNative_nativeLoadModel(
        JNIEnv * env, jobject /* thiz */, jstring jpath, jint nCtx, jint nThreads) {
    std::lock_guard<std::mutex> lock(g_mutex);
    ensure_backend();
    unload_locked();

    const char * path = env->GetStringUTFChars(jpath, nullptr);
    if (!path) return JNI_FALSE;

    LOGI("Loading GGUF model: %s (ctx=%d, threads=%d)", path, nCtx, nThreads);

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;
    mparams.use_mmap = true;
    mparams.use_mlock = false;

    g_model = llama_load_model_from_file(path, mparams);
    env->ReleaseStringUTFChars(jpath, path);

    if (!g_model) {
        LOGE("Failed to load GGUF model.");
        return JNI_FALSE;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(std::max(512, nCtx));
    cparams.n_threads = std::max(1, nThreads);
    cparams.n_threads_batch = std::max(1, nThreads);

    g_ctx = llama_new_context_with_model(g_model, cparams);
    if (!g_ctx) {
        LOGE("Failed to create llama_context.");
        unload_locked();
        return JNI_FALSE;
    }

    LOGI("Model loaded successfully.");
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_aion_assistant_core_ai_LlamaNative_nativeUnloadModel(JNIEnv * /* env */, jobject /* thiz */) {
    g_stop_requested.store(true);
    std::lock_guard<std::mutex> lock(g_mutex);
    unload_locked();
    LOGI("Model unloaded.");
}

JNIEXPORT jboolean JNICALL
Java_com_aion_assistant_core_ai_LlamaNative_nativeIsLoaded(JNIEnv * /* env */, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return (g_model != nullptr && g_ctx != nullptr) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_aion_assistant_core_ai_LlamaNative_nativeStopGeneration(JNIEnv * /* env */, jobject /* thiz */) {
    g_stop_requested.store(true);
}

JNIEXPORT jstring JNICALL
Java_com_aion_assistant_core_ai_LlamaNative_nativeGetArchitecture(JNIEnv * env, jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model) return env->NewStringUTF("unknown");
    char buf[128] = {0};
    int res = llama_model_meta_val_str(g_model, "general.architecture", buf, sizeof(buf));
    if (res <= 0) {
        llama_model_desc(g_model, buf, sizeof(buf));
    }
    return env->NewStringUTF(buf);
}

JNIEXPORT jint JNICALL
Java_com_aion_assistant_core_ai_LlamaNative_nativeGenerateStream(
        JNIEnv * env, jobject /* thiz */, jstring jprompt, jint maxTokens,
        jfloat temperature, jfloat topP, jobject callback) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_ctx) {
        LOGE("Cannot generate: model not loaded.");
        return -1;
    }

    g_stop_requested.store(false);
    llama_kv_cache_clear(g_ctx);

    const char * prompt_cstr = env->GetStringUTFChars(jprompt, nullptr);
    std::string prompt(prompt_cstr ? prompt_cstr : "");
    env->ReleaseStringUTFChars(jprompt, prompt_cstr);

    const int n_ctx = llama_n_ctx(g_ctx);
    std::vector<llama_token> prompt_tokens(prompt.size() + 32);
    int n_prompt = llama_tokenize(
        g_model, prompt.c_str(), static_cast<int32_t>(prompt.size()),
        prompt_tokens.data(), static_cast<int32_t>(prompt_tokens.size()),
        true, true
    );
    if (n_prompt < 0) {
        prompt_tokens.resize(-n_prompt);
        n_prompt = llama_tokenize(
            g_model, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            prompt_tokens.data(), static_cast<int32_t>(prompt_tokens.size()),
            true, true
        );
    }
    if (n_prompt <= 0) return -2;

    if (n_prompt >= n_ctx - 32) {
        int keep = std::max(64, n_ctx - 128);
        prompt_tokens.erase(prompt_tokens.begin(), prompt_tokens.begin() + (n_prompt - keep));
        n_prompt = keep;
    } else {
        prompt_tokens.resize(n_prompt);
    }

    const int chunk_size = 128;
    llama_batch batch = llama_batch_init(chunk_size, 0, 1);

    int pos = 0;
    while (pos < n_prompt) {
        if (g_stop_requested.load()) {
            llama_batch_free(batch);
            return 0;
        }
        int cur = std::min(chunk_size, n_prompt - pos);
        batch.n_tokens = cur;
        for (int i = 0; i < cur; ++i) {
            batch.token[i] = prompt_tokens[pos + i];
            batch.pos[i] = pos + i;
            batch.n_seq_id[i] = 1;
            batch.seq_id[i][0] = 0;
            batch.logits[i] = (pos + i == n_prompt - 1) ? 1 : 0;
        }
        if (llama_decode(g_ctx, batch) != 0) {
            LOGE("llama_decode failed during prompt eval.");
            llama_batch_free(batch);
            return -3;
        }
        pos += cur;
    }

    jclass cbClass = env->GetObjectClass(callback);
    jmethodID onTokenMethod = env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)V");

    const int n_vocab = llama_n_vocab(g_model);
    std::mt19937 rng(std::random_device{}());
    std::vector<llama_token> recent_tokens;
    int generated = 0;
    std::string pending_utf8;

    while (generated < maxTokens && pos < n_ctx - 2 && !g_stop_requested.load()) {
        const float * logits = llama_get_logits_ith(g_ctx, batch.n_tokens - 1);
        llama_token next_tok = sample_token(logits, n_vocab, temperature, topP, recent_tokens, 1.12f, rng);

        if (llama_token_is_eog(g_model, next_tok)) {
            break;
        }

        recent_tokens.push_back(next_tok);
        if (recent_tokens.size() > 64) recent_tokens.erase(recent_tokens.begin());

        char piece[256];
        int n = llama_token_to_piece(g_model, next_tok, piece, sizeof(piece), 0, false);
        if (n > 0) {
            pending_utf8.append(piece, n);
            // Emit only when valid UTF-8 boundary is complete
            bool complete = true;
            unsigned char last = static_cast<unsigned char>(pending_utf8.back());
            if ((last & 0x80) != 0) {
                int len = static_cast<int>(pending_utf8.size());
                int cont = 0;
                for (int i = len - 1; i >= 0 && i >= len - 4; --i) {
                    unsigned char c = static_cast<unsigned char>(pending_utf8[i]);
                    if ((c & 0xC0) == 0x80) {
                        cont++;
                    } else {
                        int expected = ((c & 0xE0) == 0xC0) ? 1 : (((c & 0xF0) == 0xE0) ? 2 : 3);
                        complete = (cont >= expected);
                        break;
                    }
                }
            }
            if (complete && !pending_utf8.empty()) {
                jstring jtok = env->NewStringUTF(pending_utf8.c_str());
                if (jtok) {
                    env->CallVoidMethod(callback, onTokenMethod, jtok);
                    env->DeleteLocalRef(jtok);
                }
                pending_utf8.clear();
            }
        }

        batch.n_tokens = 1;
        batch.token[0] = next_tok;
        batch.pos[0] = pos;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;

        if (llama_decode(g_ctx, batch) != 0) {
            LOGE("llama_decode failed during token generation.");
            break;
        }
        pos++;
        generated++;
    }

    llama_batch_free(batch);
    return generated;
}

}
