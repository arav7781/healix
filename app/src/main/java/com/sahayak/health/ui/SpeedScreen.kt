package com.sahayak.health.ui

import android.app.Activity
import android.os.SystemClock
import android.view.View
import com.sahayak.health.app.DeviceStats
import com.sahayak.health.app.EngineHolder
import com.sahayak.health.app.ModelFiles
import com.sahayak.health.core.ChatFormat
import com.sahayak.health.core.GenerationStats
import com.sahayak.health.core.PromptBuilder
import java.io.File

/**
 * The plan's Phase 0 check: tokens per second, time to first token, memory,
 * and temperature after five minutes of work. Gate: at least 5 tokens/s.
 */
class SpeedScreen(private val activity: Activity) : Screen {
    private val page = Column.page(activity)
    override val view: View = page.first
    private val col = page.second

    private var selected: File? = null
    private var result: GenerationStats? = null
    private var resultTemp: Double? = null
    private var answer = ""
    private var error = ""

    private var heatRunning = false
    private var heatStop = false
    private var heatRuns = 0
    private var heatSum = 0.0
    private var heatLast = 0.0
    private var heatStartTemp: Double? = null
    private var heatEndTemp: Double? = null
    private var heatSeconds = 0L

    override fun refresh() {
        col.clear()
        col.title("Speed test")
        col.muted("Plan gate: at least 5 tokens per second. If slower, try 2 or 6 threads, then the 0.8B model.")

        val models = ModelFiles.list(activity)
        if (selected == null || selected !in models) {
            selected = models.firstOrNull { ModelFiles.displayName(it) == EngineHolder.loadInfo?.fileName } ?: ModelFiles.preferred(activity)
        }
        val pick = col.card("1. Model and settings")
        if (models.isEmpty()) pick.text("No model file yet. See the Setup tab.")
        if (models.isNotEmpty()) {
            pick.muted("Model file")
            pick.choices(models.map { ModelFiles.displayName(it).take(28) to it }, selected) { selected = it }
        }
        pick.muted("CPU threads (4 suits most phones)")
        pick.choices(listOf(2, 4, 6, 8).map { "$it" to it }, EngineHolder.threads) { EngineHolder.threads = it }
        pick.muted("Chat format (Auto picks from the file name; change it only for a different model family)")
        val formats: List<Pair<String, ChatFormat?>> = listOf<Pair<String, ChatFormat?>>("Auto" to null) +
            ChatFormat.all.map { it.name to it }
        pick.choices(formats, EngineHolder.formatChoice) { EngineHolder.formatChoice = it }
        val load = pick.button(if (EngineHolder.busy) "Working…" else "Load this model") {
            selected?.let { EngineHolder.load(activity, it, EngineHolder.threads) }
        }
        load.isEnabled = selected != null && !EngineHolder.busy
        pick.muted(EngineHolder.status)
        EngineHolder.loadInfo?.let { li ->
            pick.stat("Loaded", li.fileName)
            pick.stat("Load time", "${li.loadSeconds.f1()} s")
            pick.stat("Engine build", li.engineFlavour)
            li.warmup?.let { w ->
                pick.stat("Instructions read", "${w.promptTokens} tokens in ${(w.promptMs / 1000).f1()} s")
                pick.stat("Engine memory", "${w.engineMemoryMb.f1()} MB")
            }
        }

        val run = col.card("2. Speed test")
        run.muted("Writes a short answer to a fixed question and measures it.")
        val runBtn = run.button("Run speed test") { runOnce() }
        runBtn.isEnabled = EngineHolder.engine != null && !EngineHolder.busy && !heatRunning
        if (error.isNotEmpty()) run.text("⚠️ $error", color = Ui.DANGER)
        result?.let { r ->
            val tps = r.tokensPerSecond
            run.stat("Writing speed", "${tps.f2()} tokens/s")
            run.text(
                if (tps >= 5.0) "✅ Passes the 5 tokens/s gate." else "❌ Below 5 tokens/s. Try other thread counts, then the 0.8B model.",
                bold = true, color = if (tps >= 5.0) Ui.ACCENT else Ui.DANGER,
            )
            run.stat("Time to first word", "${(r.timeToFirstTokenMs / 1000).f2()} s")
            run.stat("Reading speed", "${r.promptTokensPerSecond.f1()} tokens/s")
            run.stat("Engine memory now / peak", "${r.engineMemoryMb.f0()} / ${r.enginePeakMemoryMb.f0()} MB")
            run.stat("Phone RAM free", "${DeviceStats.ram(activity).availableMb} MB")
            run.stat("Battery temperature", resultTemp?.let { "${it.f1()} °C" } ?: "?")
        }
        if (answer.isNotEmpty()) run.muted("Answer: $answer")

        val heat = col.card("3. Five-minute heat test")
        heat.muted("Runs the test again and again for 5 minutes. Keep the phone out of its case and the screen on.")
        if (!heatRunning) {
            val b = heat.button("Start the 5-minute test", primary = false) { runHeat() }
            b.isEnabled = EngineHolder.engine != null && !EngineHolder.busy
        } else {
            heat.button("Stop", primary = false) { heatStop = true }
        }
        if (heatRuns > 0) {
            heat.stat("Runs / time", "$heatRuns / $heatSeconds s")
            heat.stat("Average speed", "${(heatSum / heatRuns).f2()} tokens/s")
            heat.stat("Latest speed", "${heatLast.f2()} tokens/s")
            heat.stat("Temperature", "${heatStartTemp?.f1() ?: "?"} → ${heatEndTemp?.f1() ?: "?"} °C")
        }

        col.button("Copy all results", primary = false) { Ui.copy(activity, "speed test", report()) }
    }

    private fun runOnce() {
        error = ""
        answer = ""
        EngineHolder.run({ e ->
            e.generate(PromptBuilder.forBenchmark(), maxTokens = 96, usePrefixCache = false) { piece ->
                EngineHolder.postToMain { answer += piece }
                true
            }
        }) { r ->
            r.onSuccess { result = it.stats; resultTemp = DeviceStats.batteryTempC(activity) }
            r.onFailure { error = it.message ?: it.toString() }
            refresh()
        }
    }

    private fun runHeat() {
        heatRunning = true
        heatStop = false
        heatRuns = 0
        heatSum = 0.0
        heatStartTemp = DeviceStats.batteryTempC(activity)
        val t0 = SystemClock.elapsedRealtime()
        activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        fun next() {
            heatSeconds = (SystemClock.elapsedRealtime() - t0) / 1000
            if (heatStop || heatSeconds >= 300) {
                heatRunning = false
                activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                refresh()
                return
            }
            EngineHolder.run({ e -> e.generate(PromptBuilder.forBenchmark(), maxTokens = 64, usePrefixCache = false) }) { r ->
                r.onSuccess {
                    heatRuns++
                    heatLast = it.stats.tokensPerSecond
                    heatSum += heatLast
                    heatEndTemp = DeviceStats.batteryTempC(activity)
                }
                r.onFailure { error = it.message ?: ""; heatStop = true }
                refresh()
                next()
            }
        }
        refresh()
        next()
    }

    private fun report(): String = buildString {
        appendLine("Healix speed test")
        appendLine("Phone: ${DeviceStats.phoneSummary()}")
        val ram = DeviceStats.ram(activity)
        appendLine("RAM: ${ram.totalMb} MB total, ${ram.availableMb} MB free")
        EngineHolder.loadInfo?.let { li ->
            appendLine("Model: ${li.fileName} (${li.fileSizeMb.f0()} MB): ${li.description}")
            appendLine("Threads ${li.threads}, chat format ${li.chatFormat}, engine build ${li.engineFlavour}, load time ${li.loadSeconds.f1()} s")
            li.warmup?.let { w -> appendLine("Instructions: ${w.promptTokens} tokens read at ${w.promptTokensPerSecond.f1()} tokens/s") }
        }
        result?.let { r ->
            appendLine("Writing speed: ${r.tokensPerSecond.f2()} tokens/s (${r.generatedTokens} tokens) ${if (r.tokensPerSecond >= 5) "PASS" else "FAIL"} (gate 5)")
            appendLine("Reading speed: ${r.promptTokensPerSecond.f1()} tokens/s (${r.promptTokens} tokens)")
            appendLine("Time to first token: ${(r.timeToFirstTokenMs / 1000).f2()} s")
            appendLine("Engine memory: ${r.engineMemoryMb.f0()} MB now, ${r.enginePeakMemoryMb.f0()} MB peak")
            appendLine("Battery temperature: ${resultTemp?.f1() ?: "?"} °C")
        }
        if (heatRuns > 0) {
            appendLine("Heat test: $heatRuns runs in $heatSeconds s, average ${(heatSum / heatRuns).f2()} tokens/s, last ${heatLast.f2()}, temperature ${heatStartTemp?.f1()} -> ${heatEndTemp?.f1()} °C")
        }
        appendLine("CPU: ${EngineHolder.cpuFeatures}")
    }
}

fun Double.f0(): String = String.format(java.util.Locale.US, "%.0f", this)
