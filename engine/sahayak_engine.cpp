// Sahayak engine: a small program that runs llama.cpp and talks to the app
// over stdin/stdout. The app starts it as a child process.
//
// Why a separate program and not a JNI library: it can be built as one static
// arm64 binary with an ordinary cross compiler (no Android NDK needed), a crash
// in the model code cannot take the app down, and the operating system frees
// all model memory the moment it exits.
//
// Protocol (all numbers are decimal, every header line ends with '\n'):
//   app -> engine
//     LOAD <n_ctx> <n_threads> <path_len>\n<path bytes>
//         -> OK <model description>\n   or   ERR <message>\n
//     GEN <max_tokens> <use_cache 0|1> <prefix_len> <suffix_len> <grammar_len>\n<prefix><suffix><grammar>
//         -> zero or more  T <n>\n<n bytes of UTF-8 text>
//         -> then          R <status> <prompt_tokens> <prompt_ms> <cached_tokens> <gen_tokens> <gen_ms> <ttft_ms> <rss_kb> <peak_kb>\n
//     STOP\n            (while GEN runs) stop generating; ignored otherwise
//     GRAMMAR <len>\n<grammar bytes>   -> OK\n or ERR\n
//     CACHEFILE <len>\n<path>   -> OK\n  keep the prompt snapshot in this file too, so the
//         next start of the app skips reading the system prompt again
//   While LOAD runs the engine may send  P <percent>\n  lines (loading progress).
//     QUIT\n
//   engine -> app, once at start: READY <llama.cpp system info>\n
//   Logs go to stderr only, so stdout stays clean.
//
// The prompt is split in two: the prefix (system prompt) is evaluated once and
// a snapshot of the sequence state is kept; later requests with the same prefix
// restore the snapshot and only evaluate the suffix. This works for Qwen3.5's
// hybrid (attention + recurrent) memory, where removing part of the cache is
// not possible.

#include <algorithm>
#include <cerrno>
#include <cmath>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include <poll.h>
#include <unistd.h>

#include "llama.h"

namespace {

constexpr int STATUS_DONE          = 0;
constexpr int STATUS_STOPPED       = 1;
constexpr int STATUS_MAX_TOKENS    = 2;
constexpr int STATUS_ERR_TOKENIZE  = -1;
constexpr int STATUS_ERR_DECODE    = -2;
constexpr int STATUS_ERR_GRAMMAR   = -3;
constexpr int STATUS_ERR_CONTEXT   = -4;
constexpr int STATUS_ERR_ARGS      = -5;

int64_t now_us() {
    using namespace std::chrono;
    return duration_cast<microseconds>(steady_clock::now().time_since_epoch()).count();
}

void log_callback(ggml_log_level level, const char * text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN || level == GGML_LOG_LEVEL_INFO) {
        fputs(text, stderr);
    }
}

// ---------- stdin reader with its own buffer, so we can poll for STOP ----------
struct Input {
    std::vector<char> buf;
    size_t start = 0;

    size_t buffered() const { return buf.size() - start; }

    bool fill() {
        if (start > 0 && start == buf.size()) { buf.clear(); start = 0; }
        char tmp[65536];
        ssize_t n;
        do { n = read(0, tmp, sizeof(tmp)); } while (n < 0 && errno == EINTR);
        if (n <= 0) return false;
        buf.insert(buf.end(), tmp, tmp + n);
        return true;
    }

    bool read_line(std::string & line) {
        for (;;) {
            auto it = std::find(buf.begin() + (long) start, buf.end(), '\n');
            if (it != buf.end()) {
                line.assign(buf.begin() + (long) start, it);
                start = (size_t) (it - buf.begin()) + 1;
                return true;
            }
            if (!fill()) return false;
        }
    }

    bool read_exact(size_t n, std::string & out) {
        while (buffered() < n) if (!fill()) return false;
        out.assign(buf.data() + start, n);
        start += n;
        return true;
    }

    // True when a full line is waiting, without blocking.
    bool line_ready() {
        if (std::find(buf.begin() + (long) start, buf.end(), '\n') != buf.end()) return true;
        pollfd p{0, POLLIN, 0};
        if (poll(&p, 1, 0) > 0 && (p.revents & (POLLIN | POLLHUP))) {
            if (!fill()) return true;  // stdin closed: treat as stop
            return std::find(buf.begin() + (long) start, buf.end(), '\n') != buf.end();
        }
        return false;
    }
};

Input in;

void out_write(const char * data, size_t n) {
    while (n > 0) {
        ssize_t w = write(1, data, n);
        if (w < 0) {
            if (errno == EINTR) continue;
            exit(0);  // the app went away
        }
        data += w;
        n -= (size_t) w;
    }
}

void out_line(const std::string & s) {
    std::string line = s;
    for (char & c : line) if (c == '\n' || c == '\r') c = ' ';
    line.push_back('\n');
    out_write(line.data(), line.size());
}

void out_text(const char * data, size_t n) {
    char head[32];
    const int h = snprintf(head, sizeof(head), "T %zu\n", n);
    std::string frame(head, (size_t) h);
    frame.append(data, n);
    out_write(frame.data(), frame.size());
}

long proc_status_kb(const char * key) {
    FILE * f = fopen("/proc/self/status", "r");
    if (!f) return 0;
    char line[256];
    long v = 0;
    const size_t klen = strlen(key);
    while (fgets(line, sizeof(line), f)) {
        if (strncmp(line, key, klen) == 0) { v = strtol(line + klen, nullptr, 10); break; }
    }
    fclose(f);
    return v;
}

// ---------- model session ----------
struct Session {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    llama_batch_ext * batch = nullptr;
    const llama_vocab * vocab = nullptr;
    int n_ctx = 0;
    int n_batch = 0;
    std::string cached_prefix;
    std::vector<uint8_t> cached_state;
    int cached_prefix_tokens = 0;
    std::string model_path;
    std::string cache_file;

    void free_all() {
        if (batch) llama_batch_ext_free(batch);
        if (ctx) llama_free(ctx);
        if (model) llama_model_free(model);
        batch = nullptr; ctx = nullptr; model = nullptr; vocab = nullptr;
        cached_prefix.clear(); cached_state.clear(); cached_prefix_tokens = 0;
    }
};

Session S;

bool tokenize(const std::string & text, bool add_special, std::vector<llama_token> & out) {
    out.clear();
    if (text.empty()) return true;
    int n = -llama_tokenize(S.vocab, text.c_str(), (int32_t) text.size(), nullptr, 0, add_special, true);
    if (n <= 0) return n == 0;
    out.resize(n);
    const int got = llama_tokenize(S.vocab, text.c_str(), (int32_t) text.size(), out.data(), n, add_special, true);
    if (got < 0) return false;
    out.resize(got);
    return true;
}

bool decode_tokens(const std::vector<llama_token> & tokens, int pos0, bool want_last_logits) {
    const int n = (int) tokens.size();
    for (int i = 0; i < n; i += S.n_batch) {
        const int n_chunk = std::min(S.n_batch, n - i);
        llama_batch_ext_clear(S.batch);
        for (int j = 0; j < n_chunk; j++) {
            const int idx = llama_batch_ext_add_token(S.batch, 0, tokens[i + j]);
            if (idx < 0) return false;
            const llama_pos pos = pos0 + i + j;
            llama_batch_ext_set_pos(S.batch, idx, &pos);
        }
        if (want_last_logits && i + n_chunk == n) llama_batch_ext_set_output_logits(S.batch, n_chunk - 1, true);
        if (llama_process(S.ctx, LLAMA_PROCESS_TYPE_DECODE, S.batch) != 0) return false;
    }
    return true;
}

size_t complete_utf8_prefix(const std::string & buf) {
    const size_t n = buf.size();
    for (size_t back = 1; back <= 3 && back <= n; back++) {
        const auto c = (unsigned char) buf[n - back];
        if ((c & 0xC0) == 0x80) continue;
        size_t need = 1;
        if ((c & 0xE0) == 0xC0) need = 2;
        else if ((c & 0xF0) == 0xE0) need = 3;
        else if ((c & 0xF8) == 0xF0) need = 4;
        return back < need ? n - back : n;
    }
    return n;
}

void send_result(const double * st) {
    char line[256];
    snprintf(line, sizeof(line), "R %d %d %.3f %d %d %.3f %.3f %ld %ld",
             (int) st[0], (int) st[1], st[2], (int) st[3], (int) st[4], st[5], st[6],
             proc_status_kb("VmRSS:"), proc_status_kb("VmHWM:"));
    out_line(line);
}

int g_last_pct = -100;

bool load_progress(float progress, void *) {
    int & last = g_last_pct;
    const int pct = (int) (progress * 100.0f);
    if (pct / 5 != last / 5 || pct == 100) {
        if (pct != last) out_line("P " + std::to_string(pct));
        last = pct;
    }
    return true;
}

// --- prompt snapshot on disk -------------------------------------------------
// File: "SHYK1" magic, 64-bit key, 32-bit token count, then llama.cpp's state bytes.
// The key covers the prompt text, the model file and the context size, so a
// different model or prompt never reuses an old snapshot.

uint64_t fnv1a(const std::string & s, uint64_t h = 1469598103934665603ULL) {
    for (unsigned char ch : s) { h ^= ch; h *= 1099511628211ULL; }
    return h;
}

uint64_t snapshot_key(const std::string & prefix) {
    return fnv1a(prefix, fnv1a(S.model_path + "|" + std::to_string(S.n_ctx) + "|" +
                               std::to_string(llama_model_size(S.model))));
}

bool read_snapshot(const std::string & prefix) {
    if (S.cache_file.empty()) return false;
    FILE * f = fopen(S.cache_file.c_str(), "rb");
    if (!f) return false;
    char magic[5];
    uint64_t key = 0;
    int32_t tokens = 0;
    bool ok = fread(magic, 1, 5, f) == 5 && memcmp(magic, "SHYK1", 5) == 0 &&
              fread(&key, sizeof(key), 1, f) == 1 && key == snapshot_key(prefix) &&
              fread(&tokens, sizeof(tokens), 1, f) == 1 && tokens > 0 && tokens < S.n_ctx;
    std::vector<uint8_t> data;
    if (ok) {
        fseek(f, 0, SEEK_END);
        const long end = ftell(f);
        const long start = 5 + (long) sizeof(key) + (long) sizeof(tokens);
        ok = end > start;
        if (ok) {
            data.resize((size_t) (end - start));
            fseek(f, start, SEEK_SET);
            ok = fread(data.data(), 1, data.size(), f) == data.size();
        }
    }
    fclose(f);
    if (!ok) return false;
    if (llama_state_seq_set_data(S.ctx, data.data(), data.size(), 0) == 0) {
        llama_memory_clear(llama_get_memory(S.ctx), true);
        return false;
    }
    S.cached_state.swap(data);
    S.cached_prefix = prefix;
    S.cached_prefix_tokens = tokens;
    fprintf(stderr, "prompt snapshot read from disk (%d tokens)\n", tokens);
    return true;
}

void write_snapshot(const std::string & prefix) {
    if (S.cache_file.empty() || S.cached_state.empty()) return;
    const std::string tmp = S.cache_file + ".tmp";
    FILE * f = fopen(tmp.c_str(), "wb");
    if (!f) return;
    const uint64_t key = snapshot_key(prefix);
    const int32_t tokens = S.cached_prefix_tokens;
    bool ok = fwrite("SHYK1", 1, 5, f) == 5 && fwrite(&key, sizeof(key), 1, f) == 1 &&
              fwrite(&tokens, sizeof(tokens), 1, f) == 1 &&
              fwrite(S.cached_state.data(), 1, S.cached_state.size(), f) == S.cached_state.size();
    ok = fclose(f) == 0 && ok;
    if (ok) rename(tmp.c_str(), S.cache_file.c_str());
    else remove(tmp.c_str());
}

void cmd_load(int n_ctx, int n_threads, const std::string & path) {
    S.free_all();
    llama_model_params mparams = llama_model_default_params();
    g_last_pct = -100;
    mparams.progress_callback = load_progress;
    mparams.progress_callback_user_data = nullptr;
    S.model = llama_model_load_from_file(path.c_str(), mparams);
    if (!S.model) { out_line("ERR could not load the model file"); return; }
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = (uint32_t) n_ctx;
    cparams.n_batch = 256;
    cparams.n_ubatch = 256;
    cparams.n_seq_max = 1;
    cparams.n_threads = n_threads;
    cparams.n_threads_batch = n_threads;
    S.ctx = llama_init_from_model(S.model, cparams);
    if (!S.ctx) { S.free_all(); out_line("ERR not enough memory for the model context"); return; }
    S.vocab = llama_model_get_vocab(S.model);
    S.n_ctx = (int) llama_n_ctx(S.ctx);
    S.n_batch = (int) llama_n_batch(S.ctx);
    S.batch = llama_batch_ext_init(S.ctx);
    S.model_path = path;
    char desc[256];
    llama_model_desc(S.model, desc, sizeof(desc));
    char info[512];
    snprintf(info, sizeof(info), "OK %s | %.2f GiB | %.2fB params | context %d | %d threads",
             desc, (double) llama_model_size(S.model) / 1073741824.0,
             (double) llama_model_n_params(S.model) / 1e9, S.n_ctx, n_threads);
    out_line(info);
}


// Greedy sampling with the grammar checked lazily. The model's vocabulary is large
// (about 250k tokens for Qwen3.5), and asking the grammar about every token on every
// step costs more than running the model. So: take the best token, ask the grammar
// about that one only; if it is not allowed, ask about the 64 best; only if none of
// those fit, ask about the whole vocabulary. Same answer as checking everything first.
llama_token sample_fast(llama_sampler * grammar) {
    const float * logits = llama_get_logits_ith(S.ctx, -1);
    const int n_vocab = llama_vocab_n_tokens(S.vocab);
    int best = 0;
    for (int i = 1; i < n_vocab; i++) if (logits[i] > logits[best]) best = i;
    if (!grammar) return best;
    llama_token_data one = { best, logits[best], 0.0f };
    llama_token_data_array arr = { &one, 1, -1, false };
    llama_sampler_apply(grammar, &arr);
    llama_token id = -1;
    if (one.logit != -INFINITY) id = best;
    if (id < 0) {
        static std::vector<llama_token_data> cand;
        cand.resize((size_t) n_vocab);
        for (int i = 0; i < n_vocab; i++) cand[i] = { i, logits[i], 0.0f };
        const size_t k = std::min<size_t>(64, cand.size());
        std::partial_sort(cand.begin(), cand.begin() + k, cand.end(),
                          [](const llama_token_data & a, const llama_token_data & b) { return a.logit > b.logit; });
        for (int pass = 0; pass < 2 && id < 0; pass++) {
            const size_t n = pass == 0 ? k : cand.size();
            if (pass == 1) for (size_t i = 0; i < cand.size(); i++) cand[i] = { (llama_token) i, logits[i], 0.0f };
            llama_token_data_array a = { cand.data(), n, -1, false };
            llama_sampler_apply(grammar, &a);
            float bl = -INFINITY;
            for (size_t i = 0; i < n; i++) if (cand[i].logit > bl) { bl = cand[i].logit; id = cand[i].id; }
            if (bl == -INFINITY) id = -1;
        }
        // Nothing fits (should not happen): end the answer; the app's parser reports it.
        if (id < 0) return llama_vocab_eos(S.vocab);
    }
    llama_sampler_accept(grammar, id);
    return id;
}

void cmd_generate(int max_tokens, bool use_cache, const std::string & prefix, const std::string & suffix,
                  const std::string & grammar) {
    double st[7] = {0};
    const int64_t t_start = now_us();
    if (!S.ctx || suffix.empty()) { st[0] = STATUS_ERR_ARGS; send_result(st); return; }

    llama_sampler * smpl = nullptr;   // the grammar, if any; sampling itself is greedy
    if (!grammar.empty()) {
        smpl = llama_sampler_init_grammar(S.vocab, grammar.c_str(), "root");
        if (!smpl) { st[0] = STATUS_ERR_GRAMMAR; send_result(st); return; }
    }

    auto fail = [&](int code) { if (smpl) llama_sampler_free(smpl); st[0] = code; send_result(st); };

    llama_memory_t mem = llama_get_memory(S.ctx);
    std::vector<llama_token> prefix_tokens, suffix_tokens;
    int pos = 0, evaluated = 0;
    const bool cache_hit = use_cache && !prefix.empty() && prefix == S.cached_prefix && !S.cached_state.empty();

    llama_memory_clear(mem, true);
    if (cache_hit) {
        if (llama_state_seq_set_data(S.ctx, S.cached_state.data(), S.cached_state.size(), 0) == 0) {
            S.cached_prefix.clear(); S.cached_state.clear();
            llama_memory_clear(mem, true);
        } else {
            pos = S.cached_prefix_tokens;
            st[3] = pos;
        }
    }
    if (pos == 0 && !prefix.empty() && use_cache && read_snapshot(prefix)) {
        pos = S.cached_prefix_tokens;
        st[3] = pos;
    }
    if (pos == 0 && !prefix.empty()) {
        if (!tokenize(prefix, true, prefix_tokens)) return fail(STATUS_ERR_TOKENIZE);
        if ((int) prefix_tokens.size() >= S.n_ctx) return fail(STATUS_ERR_CONTEXT);
        if (!decode_tokens(prefix_tokens, 0, false)) return fail(STATUS_ERR_DECODE);
        pos = (int) prefix_tokens.size();
        evaluated += pos;
        if (use_cache) {
            const size_t size = llama_state_seq_get_size(S.ctx, 0);
            S.cached_state.resize(size);
            const size_t got = llama_state_seq_get_data(S.ctx, S.cached_state.data(), size, 0);
            if (got == 0) { S.cached_state.clear(); S.cached_prefix.clear(); }
            else {
                S.cached_state.resize(got); S.cached_prefix = prefix; S.cached_prefix_tokens = pos;
                write_snapshot(prefix);
            }
        }
    }
    if (!tokenize(suffix, prefix.empty(), suffix_tokens)) return fail(STATUS_ERR_TOKENIZE);
    if (pos + (int) suffix_tokens.size() + 1 >= S.n_ctx) return fail(STATUS_ERR_CONTEXT);
    if (!decode_tokens(suffix_tokens, pos, true)) return fail(STATUS_ERR_DECODE);
    pos += (int) suffix_tokens.size();
    evaluated += (int) suffix_tokens.size();

    const int64_t t_prompt_end = now_us();
    st[1] = evaluated;
    st[2] = (double) (t_prompt_end - t_start) / 1000.0;

    const int limit = std::min(max_tokens, S.n_ctx - pos - 1);
    std::string pending, line;
    int n_gen = 0, status = STATUS_MAX_TOKENS;
    char piece[256];
    while (n_gen < limit) {
        // A STOP line from the app ends generation early.
        if (in.line_ready()) {
            if (!in.read_line(line) || line == "STOP") { status = STATUS_STOPPED; break; }
        }
        const llama_token id = sample_fast(smpl);
        if (n_gen == 0) st[6] = (double) (now_us() - t_start) / 1000.0;
        if (llama_vocab_is_eog(S.vocab, id)) { status = STATUS_DONE; break; }
        n_gen++;
        const int n_piece = llama_token_to_piece(S.vocab, id, piece, sizeof(piece), 0, false);
        if (n_piece > 0) pending.append(piece, (size_t) n_piece);
        const size_t ready = complete_utf8_prefix(pending);
        if (ready > 0) { out_text(pending.data(), ready); pending.erase(0, ready); }

        llama_batch_ext_clear(S.batch);
        const int idx = llama_batch_ext_add_token(S.batch, 0, id);
        const llama_pos p = pos;
        llama_batch_ext_set_pos(S.batch, idx, &p);
        llama_batch_ext_set_output_logits(S.batch, idx, true);
        if (llama_process(S.ctx, LLAMA_PROCESS_TYPE_DECODE, S.batch) != 0) { status = STATUS_ERR_DECODE; break; }
        pos++;
    }
    if (status != STATUS_STOPPED && !pending.empty() && complete_utf8_prefix(pending) == pending.size()) {
        out_text(pending.data(), pending.size());
    }
    st[0] = status;
    st[4] = n_gen;
    st[5] = (double) (now_us() - t_prompt_end) / 1000.0;
    if (smpl) llama_sampler_free(smpl);
    send_result(st);
}

bool parse_ints(const std::string & s, std::vector<long> & v) {
    v.clear();
    const char * p = s.c_str();
    char * end;
    while (*p) {
        while (*p == ' ') p++;
        if (!*p) break;
        errno = 0;
        long x = strtol(p, &end, 10);
        if (end == p || errno) return false;
        v.push_back(x);
        p = end;
    }
    return true;
}

} // namespace

int main() {
    llama_log_set(log_callback, nullptr);
    llama_backend_init();
    out_line(std::string("READY ") + llama_print_system_info());

    std::string line, a, b, c;
    std::vector<long> nums;
    while (in.read_line(line)) {
        const size_t sp = line.find(' ');
        const std::string cmd = line.substr(0, sp);
        const std::string rest = sp == std::string::npos ? "" : line.substr(sp + 1);
        if (cmd == "QUIT") break;
        if (cmd == "STOP" || cmd.empty()) continue;  // late STOP after a reply finished
        if (!parse_ints(rest, nums)) { out_line("ERR bad request"); continue; }
        if (cmd == "LOAD" && nums.size() == 3) {
            if (!in.read_exact((size_t) nums[2], a)) break;
            cmd_load((int) nums[0], (int) nums[1], a);
        } else if (cmd == "GEN" && nums.size() == 5) {
            if (!in.read_exact((size_t) nums[2], a) || !in.read_exact((size_t) nums[3], b) ||
                !in.read_exact((size_t) nums[4], c)) break;
            cmd_generate((int) nums[0], nums[1] != 0, a, b, c);
        } else if (cmd == "CACHEFILE" && nums.size() == 1) {
            if (!in.read_exact((size_t) nums[0], a)) break;
            S.cache_file = a;
            out_line("OK");
        } else if (cmd == "GRAMMAR" && nums.size() == 1) {
            if (!in.read_exact((size_t) nums[0], a)) break;
            llama_sampler * g = S.vocab ? llama_sampler_init_grammar(S.vocab, a.c_str(), "root") : nullptr;
            out_line(g ? "OK" : "ERR grammar did not parse");
            if (g) llama_sampler_free(g);
        } else {
            out_line("ERR unknown request");
        }
    }
    S.free_all();
    llama_backend_free();
    return 0;
}
