package com.sahayak.health.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import kotlin.math.sin

/**
 * Healix's agents, drawn as a row of connected nodes. Each one is a real step every
 * request goes through: Listener (speech to text), Triage (emergency words, no model),
 * Planner (the on-device model picks a tool), Safety (the code gate that allows or
 * blocks it), Action (does it, after your yes) and Lab (the phone-sensor health checks).
 * The active agent glows, a light travels along the line to it, and finished ones get a tick.
 */
class AgentStrip(context: Context) : View(context) {
    enum class Agent(val emoji: String, val label: String, val doing: String, val doingHi: String) {
        LISTENER("👂", "Listener", "turning your voice into words", "आपकी आवाज़ को शब्दों में बदल रहा है"),
        TRIAGE("🚑", "Triage", "checking for emergency words", "इमरजेंसी शब्द जाँच रहा है"),
        PLANNER("🧠", "Planner", "choosing the right tool", "सही काम चुन रहा है"),
        SAFETY("🛡", "Safety", "checking it's safe and allowed", "जाँच रहा है कि यह सुरक्षित है"),
        ACTION("⚙", "Action", "doing it, after your yes", "आपकी हाँ के बाद काम कर रहा है"),
        LAB("🩺", "Lab", "reading the phone's sensors", "फ़ोन के सेंसर पढ़ रहा है"),
    }

    enum class State { IDLE, ACTIVE, DONE }

    private val states = HashMap<Agent, State>().apply { Agent.values().forEach { put(it, State.IDLE) } }
    private var lastDone: Agent? = null
    private val start = System.currentTimeMillis()
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val emoji = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    /** Called when the active agent changes, with a line for the caption. */
    var onChange: ((Agent?, String) -> Unit)? = null

    fun set(agent: Agent, state: State) {
        if (state == State.DONE) lastDone = agent
        states[agent] = state
        val active = Agent.values().lastOrNull { states[it] == State.ACTIVE }
        onChange?.invoke(active, active?.let { "${it.label} agent: ${it.doing}" } ?: "")
        postInvalidateOnAnimation()
    }

    fun activate(agent: Agent) {
        // Everything still active before this one is finished.
        Agent.values().forEach { if (states[it] == State.ACTIVE && it != agent) { states[it] = State.DONE; lastDone = it } }
        set(agent, State.ACTIVE)
    }

    fun finishAll() {
        Agent.values().forEach { if (states[it] == State.ACTIVE) states[it] = State.DONE }
        onChange?.invoke(null, "")
        postInvalidateOnAnimation()
    }

    fun reset() {
        Agent.values().forEach { states[it] = State.IDLE }
        lastDone = null
        onChange?.invoke(null, "")
        postInvalidateOnAnimation()
    }

    /** "👂 → 🚑 → 🧠 → 🛡 → ⚙" for the agents that took part. */
    fun trace(): String = Agent.values().filter { states[it] != State.IDLE }.joinToString(" → ") { it.emoji }

    override fun onDraw(canvas: Canvas) {
        val agents = Agent.values()
        val w = width.toFloat(); val h = height.toFloat()
        val pad = 26 * density
        val step = (w - 2 * pad) / (agents.size - 1)
        val cy = h * 0.40f
        val r = 17 * density
        val t = (System.currentTimeMillis() - start) / 1000.0
        var animating = false

        // The line that joins the agents.
        stroke.strokeWidth = 2 * density
        stroke.color = Color.argb(60, 255, 255, 255)
        canvas.drawLine(pad, cy, w - pad, cy, stroke)

        // A light travelling from the last finished agent to the active one.
        val active = agents.lastOrNull { states[it] == State.ACTIVE }
        if (active != null) {
            animating = true
            val from = (lastDone ?: agents[maxOf(active.ordinal - 1, 0)]).ordinal
            if (from != active.ordinal) {
                val x0 = pad + from * step; val x1 = pad + active.ordinal * step
                stroke.color = Color.argb(150, 255, 160, 70)
                canvas.drawLine(x0, cy, x1, cy, stroke)
                val p = ((t * 1.4) % 1.0).toFloat()
                val x = x0 + (x1 - x0) * p
                fill.shader = RadialGradient(x, cy, 9 * density, intArrayOf(Color.argb(255, 255, 220, 150), Color.argb(0, 255, 140, 40)), null, Shader.TileMode.CLAMP)
                canvas.drawCircle(x, cy, 9 * density, fill)
                fill.shader = null
            }
        }

        for ((i, a) in agents.withIndex()) {
            val cx = pad + i * step
            val st = states[a]!!
            if (st == State.ACTIVE) {
                val pulse = (0.5 + 0.5 * sin(t * 5)).toFloat()
                fill.shader = RadialGradient(cx, cy, r * 2.0f, intArrayOf(Color.argb((120 + 100 * pulse).toInt(), 255, 140, 40), Color.argb(0, 255, 140, 40)), null, Shader.TileMode.CLAMP)
                canvas.drawCircle(cx, cy, r * (1.7f + 0.25f * pulse), fill)
                fill.shader = null
            }
            fill.color = when (st) {
                State.ACTIVE -> Color.argb(255, 255, 248, 240)
                State.DONE -> Color.argb(235, 232, 247, 236)
                State.IDLE -> Color.argb(40, 255, 255, 255)
            }
            canvas.drawCircle(cx, cy, r, fill)
            stroke.strokeWidth = 2 * density
            stroke.color = when (st) {
                State.ACTIVE -> Color.rgb(255, 122, 26)
                State.DONE -> Color.rgb(46, 173, 75)
                State.IDLE -> Color.argb(70, 255, 255, 255)
            }
            canvas.drawCircle(cx, cy, r, stroke)
            emoji.textSize = 17 * density
            emoji.alpha = if (st == State.IDLE) 140 else 255
            canvas.drawText(a.emoji, cx, cy + 6 * density, emoji)
            if (st == State.DONE) {
                fill.color = Color.rgb(46, 173, 75)
                val bx = cx + r * 0.72f; val by = cy - r * 0.72f
                canvas.drawCircle(bx, by, 6.5f * density, fill)
                label.textSize = 9 * density
                label.color = Color.WHITE
                canvas.drawText("✓", bx, by + 3.2f * density, label)
            }
            label.textSize = 11 * density
            label.color = if (st == State.IDLE) Color.argb(150, 255, 255, 255) else Color.WHITE
            canvas.drawText(a.label, cx, cy + r + 14 * density, label)
        }
        if (animating) postInvalidateOnAnimation()
    }
}
