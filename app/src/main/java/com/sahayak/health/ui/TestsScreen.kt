package com.sahayak.health.ui

import android.app.Activity
import android.view.View
import com.sahayak.health.app.EngineHolder
import com.sahayak.health.app.TrainingLog
import com.sahayak.health.core.PromptBuilder
import com.sahayak.health.core.ToolTestOutcome
import com.sahayak.health.core.ToolTests

/** The agent gate: 13 of 14 spoken-style commands give the right tool call. */
class TestsScreen(private val activity: Activity) : Screen {
    private val page = Column.page(activity)
    override val view: View = page.first
    private val col = page.second

    private var useGrammar = true
    private val outcomes = mutableListOf<ToolTestOutcome>()
    private var running = false
    private var error = ""

    override fun refresh() {
        col.clear()
        col.title("Tool-call tests")
        col.muted(
            "Runs ${ToolTests.cases.size} test commands (English, Hindi and Hinglish) and checks the model picks the " +
                "right skill and details. Plan gate: ${ToolTests.GATE_PASS_COUNT} of ${ToolTests.cases.size}.",
        )
        val opts = col.card()
        opts.muted("JSON grammar (keeps the model's answer in the right shape). Turn it off to see the raw model.")
        opts.choices(listOf("Grammar on" to true, "Grammar off" to false), useGrammar) { useGrammar = it }
        val b = opts.button(if (running) "Running… ${outcomes.size}/${ToolTests.cases.size}" else "Run the ${ToolTests.cases.size} tests") { runAll() }
        b.isEnabled = !running && EngineHolder.engine != null && !EngineHolder.busy
        if (EngineHolder.engine == null) opts.muted("Load a model first (it loads by itself once a model file is in place).")
        if (error.isNotEmpty()) opts.text("⚠️ $error", color = Ui.DANGER)

        if (outcomes.isNotEmpty()) {
            val passed = outcomes.count { it.passed }
            val res = col.card("Result")
            res.text("$passed of ${outcomes.size} passed", 22f, bold = true)
            if (outcomes.size == ToolTests.cases.size) {
                val ok = passed >= ToolTests.GATE_PASS_COUNT
                res.text(
                    if (ok) "✅ Meets the Phase 1 gate." else "❌ Below the gate. Copy the results and share them so the prompt or model can be tuned.",
                    bold = true, color = if (ok) Ui.ACCENT else Ui.DANGER,
                )
            }
            outcomes.forEach { o ->
                val c = col.card()
                c.text("${if (o.passed) "✅" else "❌"} ${o.case.input}", bold = true)
                c.muted("expected ${o.case.tool} · got ${o.got.ifEmpty { "(nothing)" }}")
                if (!o.passed) c.muted("why: ${o.why}")
                o.stats?.let { c.muted("${(it.timeToFirstTokenMs / 1000).f1()} s to first word, ${it.tokensPerSecond.f1()} tokens/s") }
            }
            col.button("Copy results", primary = false) { Ui.copy(activity, "tool tests", report()) }
        }
    }

    private fun runAll() {
        outcomes.clear()
        running = true
        error = ""
        refresh()
        val format = PromptBuilder.format.name
        EngineHolder.run({ e ->
            ToolTests.runAll(e, useGrammar) { _, o ->
                TrainingLog.append(activity, o.case.input, o.got, if (o.passed) "test_pass" else "test_fail", format)
                EngineHolder.postToMain { outcomes += o; refresh() }
            }
        }) { r ->
            running = false
            r.onFailure { error = it.message ?: it.toString() }
            refresh()
        }
    }

    private fun report(): String = buildString {
        val li = EngineHolder.loadInfo
        appendLine("Healix tool tests: ${outcomes.count { it.passed }}/${outcomes.size} passed (gate ${ToolTests.GATE_PASS_COUNT}), grammar ${if (useGrammar) "on" else "off"}")
        appendLine("Model: ${li?.fileName}, format ${li?.chatFormat}, threads ${li?.threads}")
        outcomes.forEach { o ->
            appendLine("${if (o.passed) "PASS" else "FAIL"} | ${o.case.input} | expected ${o.case.tool} | got ${o.got} | ${o.why}")
        }
    }
}
