package com.sahayak.health.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The assistant's face: a glowing, softly lit sphere with light moving inside
 * it, drawn every frame. It breathes when idle, ripples with your voice while
 * listening, swirls while thinking and pulses with a wave while speaking.
 * Plain Canvas drawing, so it costs nothing extra in the APK.
 */
class OrbView(context: Context) : View(context) {

    enum class Mode { LOADING, IDLE, LISTENING, THINKING, SPEAKING, ALERT }

    var mode: Mode = Mode.IDLE
        set(value) {
            if (field != value) { field = value; modeChangedAt = now() }
        }

    /** 0..100 while loading. */
    var progress: Int = 0

    /** Voice loudness 0..1 while listening; smoothed here. */
    fun setLevel(level: Float) { targetLevel = level }

    private var targetLevel = 0f
    private var level = 0f
    private var modeChangedAt = now()
    private val start = now()
    private var lastFrame = now()

    // Colours blend smoothly from one mode to the next.
    private var cA = floatArrayOf(0.24f, 0.86f, 0.62f)
    private var cB = floatArrayOf(0.06f, 0.43f, 0.35f)
    private var cC = floatArrayOf(0.02f, 0.16f, 0.18f)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val wave = Path()
    private val arc = RectF()

    private fun now() = System.nanoTime() / 1e9

    private fun palette(m: Mode): Triple<FloatArray, FloatArray, FloatArray> = when (m) {
        Mode.LOADING -> Triple(rgb(0x9FC4FF), rgb(0x2D5BA8), rgb(0x0A1B42))
        Mode.IDLE -> Triple(rgb(0x8FF0FF), rgb(0x2F7FE0), rgb(0x0A1E4A))
        Mode.LISTENING -> Triple(rgb(0xFFD08A), rgb(0xFF7A1A), rgb(0x5A1E00))
        Mode.THINKING -> Triple(rgb(0xC9A2FF), rgb(0x6B4BD8), rgb(0x1C1250))
        Mode.SPEAKING -> Triple(rgb(0xC6F7A8), rgb(0x2EAD4B), rgb(0x0A3A1A))
        Mode.ALERT -> Triple(rgb(0xFF9C8A), rgb(0xD33A2C), rgb(0x4A0C0A))
    }

    private fun rgb(c: Int) = floatArrayOf(((c shr 16) and 255) / 255f, ((c shr 8) and 255) / 255f, (c and 255) / 255f)

    private fun blend(cur: FloatArray, to: FloatArray, k: Float) {
        for (i in 0..2) cur[i] += (to[i] - cur[i]) * k
    }

    private fun col(c: FloatArray, alpha: Float = 1f, lighten: Float = 0f): Int {
        fun ch(v: Float) = ((v + (1f - v) * lighten).coerceIn(0f, 1f) * 255).toInt()
        return Color.argb((alpha.coerceIn(0f, 1f) * 255).toInt(), ch(c[0]), ch(c[1]), ch(c[2]))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t = now()
        val dt = (t - lastFrame).coerceIn(0.0, 0.1).toFloat()
        lastFrame = t
        val time = (t - start).toFloat()

        val (pa, pb, pc) = palette(mode)
        val k = min(1f, dt * 3f)
        blend(cA, pa, k); blend(cB, pb, k); blend(cC, pc, k)
        level += (targetLevel - level) * min(1f, dt * 12f)
        if (mode != Mode.LISTENING) targetLevel *= 0.9f

        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val maxR = min(w, h) / 2f * 0.62f

        // Breathing and reacting.
        val breathe = when (mode) {
            Mode.IDLE, Mode.LOADING -> 0.035f * sin(time * 1.6f)
            Mode.LISTENING -> 0.02f * sin(time * 3f) + 0.10f * level
            Mode.THINKING -> 0.025f * sin(time * 4.2f)
            Mode.SPEAKING -> 0.05f * (0.5f + 0.5f * sin(time * 9f)) * (0.6f + 0.4f * sin(time * 2.3f))
            Mode.ALERT -> 0.05f * sin(time * 6f)
        }
        val r = maxR * (0.9f + breathe)

        // 1) Soft outer glow.
        paint.shader = RadialGradient(cx, cy, r * 1.75f,
            intArrayOf(col(cA, 0.42f), col(cB, 0.16f), col(cB, 0f)), floatArrayOf(0.45f, 0.72f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 1.75f, paint)

        // 2) Rings for listening (ripples) and loading (progress).
        drawRings(canvas, cx, cy, r, time)

        // 3) The sphere: lit from the top left, dark at the bottom right, for depth.
        paint.shader = RadialGradient(cx - r * 0.35f, cy - r * 0.4f, r * 1.55f,
            intArrayOf(col(cA, 1f, 0.15f), col(cB), col(cC)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, paint)

        // 4) Light moving inside the glass: three soft blobs on slow orbits.
        val speed = when (mode) {
            Mode.THINKING -> 2.6f
            Mode.SPEAKING -> 1.8f
            Mode.LISTENING -> 1.4f + level
            Mode.ALERT -> 2f
            else -> 0.7f
        }
        for (i in 0 until 3) {
            val phase = time * speed * (0.6f + 0.25f * i) + i * 2.1f
            val orbit = r * (0.28f + 0.08f * sin(time * 0.7f + i))
            val bx = cx + cos(phase) * orbit
            val by = cy + sin(phase * 1.3f) * orbit * 0.75f
            val br = r * (0.42f - 0.06f * i)
            val c = if (i == 1) cA else floatArrayOf(cA[0] * 0.7f + 0.3f, cA[1] * 0.7f + 0.3f, cA[2] * 0.7f + 0.3f)
            paint.shader = RadialGradient(bx, by, br, intArrayOf(col(c, 0.55f), col(c, 0f)), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(bx, by, br, paint)
        }

        // 5) Glassy rim and highlight.
        paint.shader = RadialGradient(cx, cy, r, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, col(cA, 0.35f, 0.4f)),
            floatArrayOf(0f, 0.86f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, paint)
        val hx = cx - r * 0.38f
        val hy = cy - r * 0.45f
        paint.shader = RadialGradient(hx, hy, r * 0.42f, intArrayOf(Color.argb(170, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null, Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(hx - r * 0.42f, hy - r * 0.28f, hx + r * 0.42f, hy + r * 0.28f), paint)
        paint.shader = null

        // 6) Speaking: a living sound wave across the middle.
        if (mode == Mode.SPEAKING || mode == Mode.LISTENING) drawWave(canvas, cx, cy, r, time)

        // 7) Thinking: a bright arc circling the sphere.
        if (mode == Mode.THINKING) {
            stroke.shader = null
            stroke.strokeWidth = r * 0.06f
            stroke.color = col(cA, 0.9f, 0.3f)
            val rr = r * 1.18f
            arc.set(cx - rr, cy - rr, cx + rr, cy + rr)
            val startAngle = (time * 240f) % 360f
            canvas.drawArc(arc, startAngle, 70f + 40f * sin(time * 3f), false, stroke)
            stroke.color = col(cA, 0.45f, 0.3f)
            canvas.drawArc(arc, startAngle + 180f, 40f, false, stroke)
        }

        postInvalidateOnAnimation()
    }

    private fun drawRings(canvas: Canvas, cx: Float, cy: Float, r: Float, time: Float) {
        stroke.shader = null
        when (mode) {
            Mode.LISTENING -> {
                for (i in 0 until 3) {
                    val p = ((time * 0.8f + i / 3f) % 1f)
                    val rr = r * (1.05f + p * (0.55f + 0.5f * level))
                    stroke.strokeWidth = r * 0.03f * (1f - p)
                    stroke.color = col(cA, (1f - p) * (0.35f + 0.5f * level), 0.3f)
                    canvas.drawCircle(cx, cy, rr, stroke)
                }
            }
            Mode.LOADING -> {
                val rr = r * 1.22f
                arc.set(cx - rr, cy - rr, cx + rr, cy + rr)
                stroke.strokeWidth = r * 0.05f
                stroke.color = col(cA, 0.18f)
                canvas.drawCircle(cx, cy, rr, stroke)
                stroke.color = col(cA, 0.95f, 0.3f)
                canvas.drawArc(arc, -90f, 3.6f * max(2, progress), false, stroke)
            }
            else -> {}
        }
    }

    private fun drawWave(canvas: Canvas, cx: Float, cy: Float, r: Float, time: Float) {
        val amp = if (mode == Mode.SPEAKING) r * 0.16f * (0.6f + 0.4f * sin(time * 5f)) else r * 0.22f * level
        if (amp < 1f) return
        wave.reset()
        val left = cx - r * 0.78f
        val span = r * 1.56f
        val steps = 48
        for (s in 0..steps) {
            val x = left + span * s / steps
            val u = s.toFloat() / steps
            val envelope = sin(u * PI.toFloat())
            val y = cy + envelope * amp * sin(u * 9f + time * 7f) * cos(u * 3f - time * 2f)
            if (s == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
        }
        stroke.strokeWidth = r * 0.035f
        stroke.color = Color.argb(220, 255, 255, 255)
        canvas.drawPath(wave, stroke)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val side = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else min(w, h)
        setMeasuredDimension(w, if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) h else side)
    }
}
