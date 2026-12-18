package com.sahayak.health.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.sahayak.health.core.ChatFormat
import com.sahayak.health.core.GenerationStats
import com.sahayak.health.core.LlamaCppEngine
import com.sahayak.health.core.PromptBuilder
import java.io.File
import java.util.concurrent.Executors

/** What happened when the model was loaded. */
data class LoadInfo(
    val fileName: String,
    val fileSizeMb: Double,
    val threads: Int,
    val chatFormat: String,
    val engineFlavour: String,
    val loadSeconds: Double,
    val description: String,
    /** Reading the fixed system prompt once, right after loading (later commands reuse it). */
    val warmup: GenerationStats?,
)

/**
 * Holds the one loaded model for the whole app. The engine is not thread-safe,
 * so every model call runs on one background thread ([run]); results come back
 * on the main thread. Screens call [addListener] to hear about changes.
 */
object EngineHolder {
    private val modelThread = Executors.newSingleThreadExecutor { r -> Thread(r, "llama-model") }
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<() -> Unit>()

    @Volatile var engine: LlamaCppEngine? = null
        private set
    var loadInfo: LoadInfo? = null
        private set
    @Volatile var busy: Boolean = false
        private set
    var status: String = "No model loaded yet."
        private set
    /** One thread per fast core: llama.cpp waits for its slowest thread, so small cores only slow it down. */
    var threads: Int = fastCores()

    fun fastCores(): Int = try {
        val maxes = (0 until 16).mapNotNull { i ->
            java.io.File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()
        }
        if (maxes.isEmpty()) 4 else {
            val top = maxes.maxOrNull() ?: 0L
            maxes.count { it >= top * 7 / 10 }.coerceIn(2, 6)
        }
    } catch (t: Throwable) { 4 }

    /** 0 to 100 while a model loads; -1 when no load is running. */
    @Volatile var loadPercent: Int = -1
        private set

    /** Chat format to use; null means "pick from the file name" (Qwen unless it says gemma or chatml). */
    var formatChoice: ChatFormat? = null
    var cpuFeatures: String = ""
        private set

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }
    private fun changed() = main.post { listeners.toList().forEach { it() } }

    fun postToMain(block: () -> Unit) { main.post(block) }

    /**
     * Runs [block] on the model thread with the loaded engine and hands the
     * outcome to [done] on the main thread.
     */
    fun <T> run(block: (LlamaCppEngine) -> T, done: (Result<T>) -> Unit) {
        val e = engine
        if (e == null) {
            done(Result.failure(IllegalStateException("Load a model first (Speed tab, or put a model file in place and reopen the app).")))
            return
        }
        busy = true
        changed()
        modelThread.execute {
            val r = try { Result.success(block(e)) } catch (t: Throwable) { Result.failure(t) }
            busy = false
            main.post { done(r); listeners.toList().forEach { it() } }
        }
    }

    /** Stops the answer being written now, if any. */
    fun stop() { engine?.requestStop() }

    fun load(context: Context, file: File, threads: Int, done: (Boolean) -> Unit = {}) {
        if (busy) return
        busy = true
        loadPercent = 0
        status = "Loading ${ModelFiles.displayName(file)}…"
        changed()
        // Keep loading even if the person switches to another app.
        Background.begin("Getting Healix ready")
        val format = formatChoice ?: ChatFormat.forModelFile(file.name)
        val app = context.applicationContext
        modelThread.execute {
            var ok = false
            try {
                engine?.close()
                engine = null
                PromptBuilder.format = format
                val candidates = EngineBinary.candidates(app)
                if (candidates.isEmpty()) throw IllegalStateException("The engine program is missing from this APK.")
                var lastError: Throwable? = null
                var started: Pair<LlamaCppEngine, EngineBinary.Choice>? = null
                val t0 = System.nanoTime()
                for (c in candidates) {
                    try {
                        val cache = java.io.File(app.filesDir, "prompt-snapshot.bin").absolutePath
                        started = LlamaCppEngine.start(
                            listOf(c.file.absolutePath), file.absolutePath, 2048, threads, cache,
                        ) { pct ->
                            // Loading the file is most of the work; reading the prompt is the last 10%.
                            loadPercent = (pct * 9) / 10
                            changed()
                        } to c
                        break
                    } catch (t: Throwable) {
                        lastError = t   // try the next, more basic flavour
                    }
                }
                val (e, choice) = started ?: throw lastError ?: IllegalStateException("Could not start the engine")
                val loadSeconds = (System.nanoTime() - t0) / 1e9
                cpuFeatures = e.systemInfo
                // Read the system prompt once now, so the first real command is quick.
                // After the first start this comes from the snapshot file and takes about a second.
                status = "Getting ready…"
                loadPercent = 92
                changed()
                val warm = e.generate(PromptBuilder.forCommand("hello"), maxTokens = 1)
                engine = e
                loadInfo = LoadInfo(
                    fileName = ModelFiles.displayName(file),
                    fileSizeMb = file.length() / 1024.0 / 1024.0,
                    threads = threads,
                    chatFormat = format.name,
                    engineFlavour = choice.flavour,
                    loadSeconds = loadSeconds,
                    description = e.description,
                    warmup = warm.stats,
                )
                status = "Ready: ${ModelFiles.displayName(file)}, $threads threads."
                ok = true
            } catch (t: Throwable) {
                loadInfo = null
                status = "Could not load the model: ${t.message}"
            } finally {
                busy = false
                loadPercent = -1
                val result = ok
                main.post {
                    Background.end(if (result) "Healix is ready. Tap to talk." else null)
                    done(result); listeners.toList().forEach { it() }
                }
            }
        }
    }
}
