// JNI bridge between the Kotlin app and llama.cpp.
//
// Kotlin side: com.sahayak.health.core.LlamaNative
//
// Design:
//  - One "session" per loaded model: model + context + batch + prefix cache.
//  - nativeGenerate(prefix, suffix): the prefix (system prompt) is evaluated once,
//    then a snapshot of the sequence state is kept in memory. Later calls with the
//    same prefix restore the snapshot and only evaluate the suffix. This works for
//    Qwen3.5's hybrid (attention + recurrent) memory, where partial cache removal
//    is not possible.
//  - Tokens are streamed to Kotlin as UTF-8 byte arrays, only once they form
//    complete characters (Hindi and other scripts often span several tokens).
//  - All calls for one session must come from the same thread (Kotlin uses a
//    single-thread dispatcher).

#include <jni.h>

#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "llama.h"
#include "ggml-backend.h"

#if defined(__ANDROID__)
#include <android/log.h>
#define LOG_TAG "SahayakLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#define LOGI(...) do { fprintf(stderr, "[sahayak] " __VA_ARGS__); fputc('\n', stderr); } while (0)
#define LOGE(...) do { fprintf(stderr, "[sahayak:error] " __VA_ARGS__); fputc('\n', stderr); } while (0)
#endif

namespace {

// Result codes returned in stats[STAT_STATUS]; Kotlin mirrors them in LlamaNative.
constexpr int STATUS_DONE          = 0;   // model finished (end-of-turn token or grammar complete)
constexpr int STATUS_STOPPED       = 1;   // Kotlin asked to stop
constexpr int STATUS_MAX_TOKENS    = 2;   // hit the token limit
constexpr int STATUS_ERR_TOKENIZE  = -1;
constexpr int STATUS_ERR_DECODE    = -2;
constexpr int STATUS_ERR_GRAMMAR   = -3;
constexpr int STATUS_ERR_CONTEXT   = -4;
constexpr int STATUS_ERR_ARGS      = -5;

// Layout of the double[] returned by nativeGenerate.
enum StatIndex {
    STAT_STATUS = 0,
    STAT_PROMPT_TOKENS,      // prompt tokens evaluated in this call (cached ones excluded)
    STAT_PROMPT_MS,          // time spent evaluating them
    STAT_CACHED_TOKENS,      // prompt tokens restored from the prefix snapshot
    STAT_GEN_TOKENS,         // tokens generated
    STAT_GEN_MS,             // time from end of prompt evaluation to end of generation
    STAT_TTFT_MS,            // time from the start of the call to the first generated token
    STAT_COUNT
};

int64_t now_us() {
    using namespace std::chrono;
    return duration_cast<microseconds>(steady_clock::now().time_since_epoch()).count();
}

void log_callback(ggml_log_level level, const char * text, void * /*user*/) {
#if defined(__ANDROID__)
    int prio = ANDROID_LOG_DEBUG;
    if (level == GGML_LOG_LEVEL_ERROR) prio = ANDROID_LOG_ERROR;
    else if (level == GGML_LOG_LEVEL_WARN) prio = ANDROID_LOG_WARN;
    else if (level == GGML_LOG_LEVEL_INFO) prio = ANDROID_LOG_INFO;
    __android_log_write(prio, "llama.cpp", text);
#else
    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) fputs(text, stderr);
#endif
}

struct Session {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    llama_batch_ext * batch = nullptr;
    const llama_vocab * vocab = nullptr;
    int n_ctx = 0;
    int n_batch = 0;

    // Prefix cache
    std::string cached_prefix;
    std::vector<uint8_t> cached_state;
    int cached_prefix_tokens = 0;
};

std::string jstring_to_utf8(JNIEnv * env, jstring s) {
    if (s == nullptr) return {};
    // GetStringUTFChars returns "modified UTF-8", which breaks emoji. Go through
    // String.getBytes("UTF-8") instead so the text reaches llama.cpp unchanged.
    jclass string_class = env->GetObjectClass(s);
    jmethodID get_bytes = env->GetMethodID(string_class, "getBytes", "(Ljava/lang/String;)[B");
    jstring charset = env->NewStringUTF("UTF-8");
    auto bytes = (jbyteArray) env->CallObjectMethod(s, get_bytes, charset);
    env->DeleteLocalRef(charset);
    env->DeleteLocalRef(string_class);
    if (env->ExceptionCheck() || bytes == nullptr) return {};
    const jsize len = env->GetArrayLength(bytes);
    std::string out((size_t) len, '\0');
    env->GetByteArrayRegion(bytes, 0, len, reinterpret_cast<jbyte *>(&out[0]));
    env->DeleteLocalRef(bytes);
    return out;
}

bool tokenize(const llama_vocab * vocab, const std::string & text, bool add_special, std::vector<llama_token> & out) {
    out.clear();
    if (text.empty()) return true;
    int n = -llama_tokenize(vocab, text.c_str(), (int32_t) text.size(), nullptr, 0, add_special, /*parse_special*/ true);
    if (n <= 0) return n == 0;
    out.resize(n);
    const int got = llama_tokenize(vocab, text.c_str(), (int32_t) text.size(), out.data(), n, add_special, true);
    if (got < 0) return false;
    out.resize(got);
    return true;
}

// Evaluates tokens starting at position pos0, in chunks of n_batch.
// Requests logits only for the very last token when want_last_logits is set.
bool decode_tokens(Session * s, const std::vector<llama_token> & tokens, int pos0, bool want_last_logits) {
    const int n = (int) tokens.size();
    for (int i = 0; i < n; i += s->n_batch) {
        const int n_chunk = std::min(s->n_batch, n - i);
        llama_batch_ext_clear(s->batch);
        for (int j = 0; j < n_chunk; j++) {
            const int idx = llama_batch_ext_add_token(s->batch, 0, tokens[i + j]);
            if (idx < 0) {
                LOGE("batch add failed (%d)", idx);
                return false;
            }
            const llama_pos pos = pos0 + i + j;
            llama_batch_ext_set_pos(s->batch, idx, &pos);
        }
        if (want_last_logits && i + n_chunk == n) {
            llama_batch_ext_set_output_logits(s->batch, n_chunk - 1, true);
        }
        const int rc = llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, s->batch);
        if (rc != 0) {
            LOGE("llama_process failed with %d", rc);
            return false;
        }
    }
    return true;
}

// Length of the longest prefix of buf that ends on a complete UTF-8 character.
size_t complete_utf8_prefix(const std::string & buf) {
    const size_t n = buf.size();
    // Look back at most 3 bytes for an unfinished multi-byte sequence.
    for (size_t back = 1; back <= 3 && back <= n; back++) {
        const auto c = (unsigned char) buf[n - back];
        if ((c & 0xC0) == 0x80) continue;            // continuation byte, keep looking
        size_t need = 1;
        if ((c & 0xE0) == 0xC0) need = 2;
        else if ((c & 0xF0) == 0xE0) need = 3;
        else if ((c & 0xF8) == 0xF0) need = 4;
        return back < need ? n - back : n;           // unfinished: hold it back
    }
    return n;
}

jdoubleArray make_stats(JNIEnv * env, const double * stats) {
    jdoubleArray arr = env->NewDoubleArray(STAT_COUNT);
    env->SetDoubleArrayRegion(arr, 0, STAT_COUNT, stats);
    return arr;
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_sahayak_health_core_LlamaNative_nativeInit(JNIEnv * env, jclass, jstring jlib_dir) {
    llama_log_set(log_callback, nullptr);
    const std::string lib_dir = jstring_to_utf8(env, jlib_dir);
    if (!lib_dir.empty()) {
        // Loads the CPU backend variants (plain arm64, dotprod, i8mm, ...) built
        // with GGML_BACKEND_DL; ggml picks the best one this phone supports.
        ggml_backend_load_all_from_path(lib_dir.c_str());
    } else {
        ggml_backend_load_all();
    }
    llama_backend_init();
    LOGI("backend initialised");
}

JNIEXPORT jstring JNICALL
Java_com_sahayak_health_core_LlamaNative_nativeSystemInfo(JNIEnv * env, jclass) {
    return env->NewStringUTF(llama_print_system_info());
}

JNIEXPORT jlong JNICALL
Java_com_sahayak_health_core_LlamaNative_nativeLoad(JNIEnv * env, jclass, jstring jpath, jint n_ctx, jint n_threads) {
    const std::string path = jstring_to_utf8(env, jpath);
    llama_model_params mparams = llama_model_default_params();
    llama_model * model = llama_model_load_from_file(path.c_str(), mparams);
    if (model == nullptr) {
        LOGE("could not load model from %s", path.c_str());
        return 0;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = (uint32_t) n_ctx;
    cparams.n_batch = 256;
    cparams.n_ubatch = 256;
    cparams.n_seq_max = 1;
    cparams.n_threads = n_threads;
    cparams.n_threads_batch = n_threads;
    llama_context * ctx = llama_init_from_model(model, cparams);
    if (ctx == nullptr) {
        LOGE("could not create a context (n_ctx=%d)", (int) n_ctx);
        llama_model_free(model);
        return 0;
    }

    auto * s = new Session();
    s->model = model;
    s->ctx = ctx;
    s->vocab = llama_model_get_vocab(model);
    s->n_ctx = (int) llama_n_ctx(ctx);
    s->n_batch = (int) llama_n_batch(ctx);
    s->batch = llama_batch_ext_init(ctx);
    LOGI("model loaded: n_ctx=%d n_batch=%d threads=%d", s->n_ctx, s->n_batch, (int) n_threads);
    return reinterpret_cast<jlong>(s);
}

JNIEXPORT jstring JNICALL
Java_com_sahayak_health_core_LlamaNative_nativeModelInfo(JNIEnv * env, jclass, jlong handle) {
    auto * s = reinterpret_cast<Session *>(handle);
    if (s == nullptr) return env->NewStringUTF("");
    char desc[256];
    llama_model_desc(s->model, desc, sizeof(desc));
    char buf[512];
    snprintf(buf, sizeof(buf), "%s | %.2f GiB | %.2fB params | context %d",
             desc,
             (double) llama_model_size(s->model) / 1024.0 / 1024.0 / 1024.0,
             (double) llama_model_n_params(s->model) / 1e9,
             s->n_ctx);
    return env->NewStringUTF(buf);
}

JNIEXPORT void JNICALL
Java_com_sahayak_health_core_LlamaNative_nativeFree(JNIEnv *, jclass, jlong handle) {
    auto * s = reinterpret_cast<Session *>(handle);
    if (s == nullptr) return;
    if (s->batch) llama_batch_ext_free(s->batch);
    if (s->ctx) llama_free(s->ctx);
    if (s->model) llama_model_free(s->model);
    delete s;
}

/**
 * Generates a reply.
 *  prefix      text that stays the same between calls (cached); may be empty
 *  suffix      the rest of the prompt; must not be empty
 *  max_tokens  limit on generated tokens
 *  grammar     GBNF grammar that constrains the output, or null for free text
 *  use_cache   false forces a full evaluation (used by the speed test)
 *  sink        object with `boolean onBytes(byte[])`; return false to stop
 * Returns double[STAT_COUNT] (see StatIndex).
 */
JNIEXPORT jdoubleArray JNICALL
Java_com_sahayak_health_core_LlamaNative_nativeGenerate(JNIEnv * env, jclass, jlong handle,
                                                        jstring jprefix, jstring jsuffix,
                                                        jint max_tokens, jstring jgrammar,
                                                        jboolean use_cache, jobject sink) {
    double stats[STAT_COUNT] = {0};
    auto * s = reinterpret_cast<Session *>(handle);
    const int64_t t_start = now_us();

    if (s == nullptr || sink == nullptr) {
        stats[STAT_STATUS] = STATUS_ERR_ARGS;
        return make_stats(env, stats);
    }

    jclass sink_class = env->GetObjectClass(sink);
    jmethodID on_bytes = env->GetMethodID(sink_class, "onBytes", "([B)Z");
    env->DeleteLocalRef(sink_class);
    if (on_bytes == nullptr) {
        env->ExceptionClear();
        stats[STAT_STATUS] = STATUS_ERR_ARGS;
        return make_stats(env, stats);
    }

    const std::string prefix = jstring_to_utf8(env, jprefix);
    const std::string suffix = jstring_to_utf8(env, jsuffix);
    const std::string grammar = jstring_to_utf8(env, jgrammar);
    if (suffix.empty()) {
        stats[STAT_STATUS] = STATUS_ERR_ARGS;
        return make_stats(env, stats);
    }

    // 1. Sampler: optional grammar, then greedy (same input -> same answer).
    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!grammar.empty()) {
        llama_sampler * g = llama_sampler_init_grammar(s->vocab, grammar.c_str(), "root");
        if (g == nullptr) {
            LOGE("grammar did not parse");
            llama_sampler_free(smpl);
            stats[STAT_STATUS] = STATUS_ERR_GRAMMAR;
            return make_stats(env, stats);
        }
        llama_sampler_chain_add(smpl, g);
    }
    llama_sampler_chain_add(smpl, llama_sampler_init_greedy());

    // 2. Prompt: restore or evaluate the prefix, then evaluate the suffix.
    llama_memory_t mem = llama_get_memory(s->ctx);
    std::vector<llama_token> prefix_tokens, suffix_tokens;
    int pos = 0;
    int evaluated = 0;
    const bool cache_hit = use_cache && !prefix.empty() && prefix == s->cached_prefix && !s->cached_state.empty();

    llama_memory_clear(mem, true);
    if (cache_hit) {
        const size_t n = llama_state_seq_set_data(s->ctx, s->cached_state.data(), s->cached_state.size(), 0);
        if (n == 0) {
            LOGE("restoring the prefix snapshot failed; evaluating again");
            s->cached_prefix.clear();
            s->cached_state.clear();
            llama_memory_clear(mem, true);
        } else {
            pos = s->cached_prefix_tokens;
            stats[STAT_CACHED_TOKENS] = pos;
        }
    }
    if (pos == 0 && !prefix.empty()) {
        if (!tokenize(s->vocab, prefix, /*add_special*/ true, prefix_tokens)) {
            llama_sampler_free(smpl);
            stats[STAT_STATUS] = STATUS_ERR_TOKENIZE;
            return make_stats(env, stats);
        }
        if ((int) prefix_tokens.size() >= s->n_ctx) {
            llama_sampler_free(smpl);
            stats[STAT_STATUS] = STATUS_ERR_CONTEXT;
            return make_stats(env, stats);
        }
        if (!decode_tokens(s, prefix_tokens, 0, false)) {
            llama_sampler_free(smpl);
            stats[STAT_STATUS] = STATUS_ERR_DECODE;
            return make_stats(env, stats);
        }
        pos = (int) prefix_tokens.size();
        evaluated += pos;
        if (use_cache) {
            const size_t size = llama_state_seq_get_size(s->ctx, 0);
            s->cached_state.resize(size);
            const size_t got = llama_state_seq_get_data(s->ctx, s->cached_state.data(), size, 0);
            if (got == 0) {
                s->cached_state.clear();
                s->cached_prefix.clear();
            } else {
                s->cached_state.resize(got);
                s->cached_prefix = prefix;
                s->cached_prefix_tokens = pos;
                LOGI("prefix snapshot saved: %d tokens, %zu bytes", pos, got);
            }
        }
    }

    // The suffix never starts the sequence when there is a prefix, so no BOS there.
    if (!tokenize(s->vocab, suffix, /*add_special*/ prefix.empty(), suffix_tokens)) {
        llama_sampler_free(smpl);
        stats[STAT_STATUS] = STATUS_ERR_TOKENIZE;
        return make_stats(env, stats);
    }
    if (pos + (int) suffix_tokens.size() + 1 >= s->n_ctx) {
        llama_sampler_free(smpl);
        stats[STAT_STATUS] = STATUS_ERR_CONTEXT;
        return make_stats(env, stats);
    }
    if (!decode_tokens(s, suffix_tokens, pos, true)) {
        llama_sampler_free(smpl);
        stats[STAT_STATUS] = STATUS_ERR_DECODE;
        return make_stats(env, stats);
    }
    pos += (int) suffix_tokens.size();
    evaluated += (int) suffix_tokens.size();

    const int64_t t_prompt_end = now_us();
    stats[STAT_PROMPT_TOKENS] = evaluated;
    stats[STAT_PROMPT_MS] = (double) (t_prompt_end - t_start) / 1000.0;

    // 3. Generate.
    const int limit = std::min((int) max_tokens, s->n_ctx - pos - 1);
    std::string pending;     // bytes not yet sent because a character is incomplete
    int n_gen = 0;
    int status = STATUS_MAX_TOKENS;
    char piece[256];

    while (n_gen < limit) {
        const llama_token id = llama_sampler_sample(smpl, s->ctx, -1);  // also accepts the token
        if (n_gen == 0) stats[STAT_TTFT_MS] = (double) (now_us() - t_start) / 1000.0;

        if (llama_vocab_is_eog(s->vocab, id)) {
            status = STATUS_DONE;
            break;
        }
        n_gen++;

        const int n_piece = llama_token_to_piece(s->vocab, id, piece, sizeof(piece), 0, /*special*/ false);
        if (n_piece > 0) pending.append(piece, (size_t) n_piece);

        const size_t ready = complete_utf8_prefix(pending);
        if (ready > 0) {
            jbyteArray arr = env->NewByteArray((jsize) ready);
            env->SetByteArrayRegion(arr, 0, (jsize) ready, reinterpret_cast<const jbyte *>(pending.data()));
            const jboolean keep_going = env->CallBooleanMethod(sink, on_bytes, arr);
            env->DeleteLocalRef(arr);
            pending.erase(0, ready);
            if (env->ExceptionCheck() || !keep_going) {
                status = STATUS_STOPPED;
                break;
            }
        }

        llama_batch_ext_clear(s->batch);
        const int idx = llama_batch_ext_add_token(s->batch, 0, id);
        const llama_pos p = pos;
        llama_batch_ext_set_pos(s->batch, idx, &p);
        llama_batch_ext_set_output_logits(s->batch, idx, true);
        if (llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, s->batch) != 0) {
            status = STATUS_ERR_DECODE;
            break;
        }
        pos++;
    }

    // Flush any bytes left (an incomplete character at the very end is dropped).
    if (status != STATUS_STOPPED && !pending.empty() && complete_utf8_prefix(pending) == pending.size()) {
        jbyteArray arr = env->NewByteArray((jsize) pending.size());
        env->SetByteArrayRegion(arr, 0, (jsize) pending.size(), reinterpret_cast<const jbyte *>(pending.data()));
        env->CallBooleanMethod(sink, on_bytes, arr);
        env->DeleteLocalRef(arr);
        if (env->ExceptionCheck()) env->ExceptionClear();
    }

    const int64_t t_end = now_us();
    stats[STAT_STATUS] = status;
    stats[STAT_GEN_TOKENS] = n_gen;
    stats[STAT_GEN_MS] = (double) (t_end - t_prompt_end) / 1000.0;
    llama_sampler_free(smpl);
    return make_stats(env, stats);
}

/** Checks that a GBNF grammar parses for this model's vocabulary. */
JNIEXPORT jboolean JNICALL
Java_com_sahayak_health_core_LlamaNative_nativeGrammarOk(JNIEnv * env, jclass, jlong handle, jstring jgrammar) {
    auto * s = reinterpret_cast<Session *>(handle);
    if (s == nullptr) return JNI_FALSE;
    const std::string grammar = jstring_to_utf8(env, jgrammar);
    llama_sampler * g = llama_sampler_init_grammar(s->vocab, grammar.c_str(), "root");
    if (g == nullptr) return JNI_FALSE;
    llama_sampler_free(g);
    return JNI_TRUE;
}

} // extern "C"
