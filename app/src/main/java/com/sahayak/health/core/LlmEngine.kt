package com.sahayak.health.core

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Result codes from the engine program (engine/sahayak_engine.cpp). */
object EngineStatus {
    const val DONE = 0
    const val STOPPED = 1
    const val MAX_TOKENS = 2
    const val ERR_TOKENIZE = -1
    const val ERR_DECODE = -2
    const val ERR_GRAMMAR = -3
    const val ERR_CONTEXT = -4
    const val ERR_ARGS = -5
}

/** Timing and outcome of one generation. */
data class GenerationStats(
    val status: Int,
    val promptTokens: Int,
    val promptMs: Double,
    val cachedTokens: Int,
    val generatedTokens: Int,
    val generationMs: Double,
    val timeToFirstTokenMs: Double,
    /** Memory used by the engine program right after this call, in MB (model included). */
    val engineMemoryMb: Double = 0.0,
    /** The most memory the engine program has used since it started, in MB. */
    val enginePeakMemoryMb: Double = 0.0,
) {
    /** Speed of writing the answer, the number the plan's 5 tokens/s gate is about. */
    val tokensPerSecond: Double
        get() = if (generationMs > 0) generatedTokens * 1000.0 / generationMs else 0.0

    /** Speed of reading the prompt. */
    val promptTokensPerSecond: Double
        get() = if (promptMs > 0) promptTokens * 1000.0 / promptMs else 0.0

    val ok: Boolean get() = status >= 0

    fun statusText(): String = when (status) {
        EngineStatus.DONE -> "finished"
        EngineStatus.STOPPED -> "stopped"
        EngineStatus.MAX_TOKENS -> "hit the token limit"
        EngineStatus.ERR_TOKENIZE -> "error: could not tokenize the prompt"
        EngineStatus.ERR_DECODE -> "error: the model failed while running"
        EngineStatus.ERR_GRAMMAR -> "error: the JSON grammar did not parse"
        EngineStatus.ERR_CONTEXT -> "error: the prompt is longer than the context"
        else -> "error code $status"
    }
}

data class GenerationResult(val text: String, val stats: GenerationStats)

/**
 * Everything the app needs from a language model. Keep all model calls behind
 * this interface (CLAUDE.md rule), so the runtime can change later
 * (for example to LiteRT-LM for Gemma) without touching the screens.
 */
interface LlmEngine : AutoCloseable {
    val description: String

    /**
     * Runs the model on [prompt]. [onText] gets each new piece of text as it is
     * written and may return false to stop early.
     */
    fun generate(
        prompt: Prompt,
        maxTokens: Int,
        grammar: String? = null,
        usePrefixCache: Boolean = true,
        onText: (String) -> Boolean = { true },
    ): GenerationResult
}

/**
 * [LlmEngine] backed by llama.cpp running in a separate program (the "engine",
 * built from engine/sahayak_engine.cpp) that this class starts and talks to over
 * stdin/stdout. A crash or out-of-memory kill in the model code then cannot take
 * the app down, and closing the engine gives all its memory back at once.
 *
 * Not thread-safe: call [generate] from one thread. [requestStop] may be called
 * from any thread.
 */
class LlamaCppEngine private constructor(
    private val process: Process,
    /** CPU features llama.cpp found, like "NEON = 1 | DOTPROD = 1". */
    val systemInfo: String,
    private val log: EngineLog,
) : LlmEngine {

    private val input = BufferedInputStream(process.inputStream, 1 shl 16)
    private val output: OutputStream = process.outputStream
    private val writeLock = Any()
    @Volatile private var generating = false

    override var description: String = ""
        private set

    /** The last lines the engine wrote to its log, for the Setup screen. */
    fun recentLog(): String = log.text()

    override fun generate(
        prompt: Prompt,
        maxTokens: Int,
        grammar: String?,
        usePrefixCache: Boolean,
        onText: (String) -> Boolean,
    ): GenerationResult {
        val prefix = prompt.prefix.toByteArray(Charsets.UTF_8)
        val suffix = prompt.suffix.toByteArray(Charsets.UTF_8)
        val gram = (grammar ?: "").toByteArray(Charsets.UTF_8)
        val all = ByteArrayOutputStream()
        generating = true
        try {
            send(
                "GEN $maxTokens ${if (usePrefixCache) 1 else 0} ${prefix.size} ${suffix.size} ${gram.size}\n",
                prefix, suffix, gram,
            )
            var stopSent = false
            while (true) {
                val head = readLine()
                when {
                    head.startsWith("T ") -> {
                        val bytes = readExact(head.substring(2).trim().toInt())
                        all.write(bytes)
                        if (!stopSent && !onText(String(bytes, Charsets.UTF_8))) {
                            requestStop()
                            stopSent = true
                        }
                    }
                    head.startsWith("R ") -> {
                        val f = head.substring(2).trim().split(" ")
                        val stats = GenerationStats(
                            status = f[0].toInt(),
                            promptTokens = f[1].toInt(),
                            promptMs = f[2].toDouble(),
                            cachedTokens = f[3].toInt(),
                            generatedTokens = f[4].toInt(),
                            generationMs = f[5].toDouble(),
                            timeToFirstTokenMs = f[6].toDouble(),
                            engineMemoryMb = f.getOrNull(7)?.toDoubleOrNull()?.div(1024.0) ?: 0.0,
                            enginePeakMemoryMb = f.getOrNull(8)?.toDoubleOrNull()?.div(1024.0) ?: 0.0,
                        )
                        return GenerationResult(String(all.toByteArray(), Charsets.UTF_8), stats)
                    }
                    else -> throw IOException("Unexpected reply from the engine: ${head.take(80)}")
                }
            }
        } finally {
            generating = false
        }
    }

    /** Asks the engine to stop the current answer early. Safe from any thread. */
    fun requestStop() {
        if (!generating) return
        try {
            send("STOP\n")
        } catch (e: IOException) {
            // The engine is gone; generate() will report it.
        }
    }

    /** Checks that a GBNF grammar parses for this model's vocabulary. */
    fun grammarOk(grammar: String): Boolean {
        val g = grammar.toByteArray(Charsets.UTF_8)
        send("GRAMMAR ${g.size}\n", g)
        return readLine() == "OK"
    }

    override fun close() {
        try {
            send("QUIT\n")
        } catch (e: IOException) {
            // already gone
        }
        try {
            if (!waitFor(process, 3000)) process.destroy()
        } catch (e: InterruptedException) {
            process.destroy()
        }
    }

    private fun send(header: String, vararg payloads: ByteArray) {
        synchronized(writeLock) {
            output.write(header.toByteArray(Charsets.UTF_8))
            for (p in payloads) output.write(p)
            output.flush()
        }
    }

    private fun readLine(): String {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) throw IOException(engineStoppedMessage())
            if (b == '\n'.code) break
            buf.write(b)
        }
        return String(buf.toByteArray(), Charsets.UTF_8)
    }

    private fun readExact(n: Int): ByteArray {
        val out = ByteArray(n)
        var off = 0
        while (off < n) {
            val got = input.read(out, off, n - off)
            if (got < 0) throw IOException(engineStoppedMessage())
            off += got
        }
        return out
    }

    private fun engineStoppedMessage(): String =
        "The model engine stopped unexpectedly. The phone may have run out of memory; " +
            "try the smaller model. Last log: ${log.lastLine()}"

    private fun loadModel(modelPath: String, contextSize: Int, threads: Int, onProgress: (Int) -> Unit) {
        val path = modelPath.toByteArray(Charsets.UTF_8)
        send("LOAD $contextSize $threads ${path.size}\n", path)
        var reply = readLine()
        while (reply.startsWith("P ")) {
            reply.removePrefix("P ").trim().toIntOrNull()?.let(onProgress)
            reply = readLine()
        }
        if (!reply.startsWith("OK")) {
            throw IOException("Could not load the model: ${reply.removePrefix("ERR").trim()}. Log: ${log.lastLine()}")
        }
        description = reply.removePrefix("OK").trim()
    }

    /** Asks the engine to keep the system prompt's work in [file], so the next app start skips it. */
    private fun setCacheFile(file: String) {
        val path = file.toByteArray(Charsets.UTF_8)
        send("CACHEFILE ${path.size}\n", path)
        readLine()
    }

    companion object {
        /**
         * Starts the engine program and loads a GGUF model file.
         * @param command the engine program and its arguments, for example
         *   listOf("/data/app/.../lib/arm64/libsahayak_engine_v82.so")
         * @param contextSize tokens of memory; 2048 is plenty for one command at a time
         * @param threads CPU threads; 4 suits most phones with 4 fast cores
         */
        fun start(
            command: List<String>,
            modelPath: String,
            contextSize: Int = 2048,
            threads: Int = 4,
            cacheFile: String? = null,
            onProgress: (Int) -> Unit = {},
        ): LlamaCppEngine {
            require(File(modelPath).isFile) { "Model file not found: $modelPath" }
            val process = ProcessBuilder(command).start()
            val log = EngineLog()
            log.drain(process)
            val first = StringBuilder()
            while (true) {
                val b = process.inputStream.read()
                if (b < 0) {
                    process.destroy()
                    throw IOException("The model engine did not start. Log: ${log.lastLine()}")
                }
                if (b == '\n'.code) break
                first.append(b.toChar())
            }
            val ready = first.toString()
            if (!ready.startsWith("READY")) {
                process.destroy()
                throw IOException("The model engine said: ${ready.take(80)}")
            }
            val engine = LlamaCppEngine(process, ready.removePrefix("READY").trim(), log)
            try {
                if (cacheFile != null) engine.setCacheFile(cacheFile)
                engine.loadModel(modelPath, contextSize, threads, onProgress)
            } catch (e: IOException) {
                engine.close()
                throw e
            }
            return engine
        }

        private fun waitFor(p: Process, ms: Long): Boolean {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) {
                try {
                    p.exitValue()
                    return true
                } catch (e: IllegalThreadStateException) {
                    Thread.sleep(50)
                }
            }
            return false
        }
    }
}

/** Keeps the last lines the engine printed to its log (stderr). */
class EngineLog {
    private val lines = ArrayDeque<String>()

    fun drain(process: Process) {
        val t = Thread {
            try {
                process.errorStream.bufferedReader(Charsets.UTF_8).forEachLine { add(it) }
            } catch (e: IOException) {
                // engine closed
            }
        }
        t.isDaemon = true
        t.name = "engine-log"
        t.start()
    }

    @Synchronized fun add(line: String) {
        lines.addLast(line)
        while (lines.size > 60) lines.removeFirst()
    }

    @Synchronized fun text(): String = lines.joinToString("\n")

    @Synchronized fun lastLine(): String = lines.lastOrNull { it.isNotBlank() } ?: "(empty)"
}
