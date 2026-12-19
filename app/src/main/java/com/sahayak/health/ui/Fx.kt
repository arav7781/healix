package com.sahayak.health.ui

import android.animation.TimeInterpolator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.widget.TextView

/**
 * Healix's look: a warm ivory canvas with slow, soft colour light drifting behind it,
 * frosted cards, and spring motion (things arrive with a small overshoot and settle,
 * the way native iPhone apps move). Everything is drawn here, no images.
 */
object Fx {
    // The Healix theme (from the logo).
    const val CANVAS = 0xFFF3F6FA.toInt()
    const val INK = 0xFF0A2A66.toInt()
    const val SUB = 0xFF4F5F78.toInt()
    const val GLASS = 0xFFFFFFFF.toInt()
    const val GLASS_LINE = 0xFFE2E8F0.toInt()
    const val NAVY = 0xFF0A2A66.toInt()
    const val INDIGO = 0xFF1670E0.toInt()   // Healix blue
    const val SKY = 0xFF19B6EC.toInt()
    const val TEAL = 0xFF0B7A65.toInt()
    const val LEAF = 0xFF0B7A65.toInt()
    const val MINT = 0xFFE2F5EF.toInt()
    const val CORAL = 0xFFF0643E.toInt()

    // Status colours: never alone, always with a shape and words (●, ▲, ■).
    const val GOOD = 0xFF0B6B58.toInt(); const val GOOD_BG = 0xFFE2F5EF.toInt()
    const val WATCH = 0xFF8A5200.toInt(); const val WATCH_BG = 0xFFFFF4E0.toInt()
    const val URGENT = 0xFFB42323.toInt(); const val URGENT_BG = 0xFFFDECEC.toInt()
    const val INFO = 0xFF1670E0.toInt(); const val INFO_BG = 0xFFE3F1FD.toInt()

    // From Arav's Healix design.
    const val LINE = 0xFFEDF1F6.toInt()          // row dividers
    const val FIELD = 0xFFCFDAE8.toInt()         // outlined buttons
    const val SUB2 = 0xFF33445E.toInt()
    const val DOT = 0xFFCBD6E4.toInt()
    const val HERO_CHIP = 0xFF16408A.toInt()
    const val HERO_SUB = 0xFFC9D6EE.toInt()
    const val HERO_ICON = 0xFF7FD8F5.toInt()
    const val RED = 0xFFC42B2B.toInt(); const val RED_LINE = 0xFFF6C9C9.toInt()
    const val AMBER = 0xFFA35A00.toInt(); const val AMBER_BG = 0xFFFFF1DF.toInt(); const val AMBER_LINE = 0xFFF1D29C.toInt()
    const val PURPLE = 0xFF5B45C9.toInt(); const val PURPLE_BG = 0xFFEEEBFB.toInt()
    const val CYAN = 0xFF0A7FA6.toInt(); const val CYAN_BG = 0xFFE0F6FC.toInt()
    const val BLUE_SOFT = 0xFFEEF6FF.toInt()

    /** A critically damped-ish spring: quick start, tiny overshoot, soft settle. */
    fun spring(tension: Float = 1.2f): TimeInterpolator = TimeInterpolator { t ->
        val x = t - 1f
        (x * x * ((tension + 1f) * x + tension) + 1f)
    }

    fun glass(context: Context, radiusDp: Int, fill: Int = GLASS, line: Int = GLASS_LINE): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            setCornerRadius(Ui.dp(context, radiusDp).toFloat())
            setStroke(maxOf(1, Ui.dp(context, 1) / 2 + 1), line)
        }

    fun gradient(context: Context, radiusDp: Int, from: Int = INDIGO, to: Int = TEAL): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(from, to)).apply {
            setCornerRadius(Ui.dp(context, radiusDp).toFloat())
        }

    /** Paints a text with a colour gradient (headlines). */
    fun gradientText(t: TextView, from: Int = INDIGO, to: Int = TEAL) {
        t.post {
            val w = t.paint.measureText(t.text.toString().lines().maxByOrNull { it.length } ?: "").coerceAtLeast(1f)
            t.paint.shader = LinearGradient(0f, 0f, w, t.textSize * 2, from, to, Shader.TileMode.CLAMP)
            t.invalidate()
        }
    }

    /** iOS-like arrival: fade, rise and scale up from 96% with a spring. */
    fun enter(v: View, delay: Long = 0, fromRight: Boolean = false) {
        v.alpha = 0f
        v.translationY = Ui.dp(v.context, 18).toFloat()
        v.scaleX = 0.96f; v.scaleY = 0.96f
        if (fromRight) v.post { v.pivotX = v.width.toFloat(); v.pivotY = v.height.toFloat() }
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setStartDelay(delay).setInterpolator(spring()).setDuration(460).start()
    }

    /** A soft press: shrinks under the finger and springs back. */
    fun pressable(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(110).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setInterpolator(spring(2.2f)).setDuration(360).start()
            }
            false
        }
    }
}

/** Slow drifting colour light behind the whole app. Stops drawing when hidden. */
class AuroraView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val start = System.nanoTime()
    private val blobs = listOf(
        floatArrayOf(0.15f, 0.08f, 0.75f, 0x334F46E5.toFloat(), 0f),
        floatArrayOf(0.90f, 0.18f, 0.65f, 0x2E14B8A6.toFloat(), 2.1f),
        floatArrayOf(0.70f, 0.92f, 0.80f, 0x26FF7A59.toFloat(), 4.2f),
        floatArrayOf(0.05f, 0.70f, 0.60f, 0x225EEAD4.toFloat(), 1.3f),
    )
    private val colors = intArrayOf(0x334F46E5, 0x2E14B8A6, 0x26FF7A59, 0x225EEAD4)
    var calm = false

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Fx.CANVAS)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val t = (System.nanoTime() - start) / 1e9f
        val m = maxOf(w, h)
        blobs.forEachIndexed { i, b ->
            val ph = b[4]
            val cx = (b[0] + 0.06f * Math.sin((t * 0.11f + ph).toDouble()).toFloat()) * w
            val cy = (b[1] + 0.05f * Math.cos((t * 0.09f + ph * 1.3f).toDouble()).toFloat()) * h
            val r = b[2] * m * (1f + 0.06f * Math.sin((t * 0.15f + ph).toDouble()).toFloat())
            paint.shader = RadialGradient(cx, cy, r, colors[i], 0x00FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r, paint)
        }
        if (!calm && isShown) postInvalidateDelayed(40)
    }
}

/** Three dots that rise and fall in turn: "Healix is thinking". */
class TypingDots(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val start = System.nanoTime()
    var running = true

    override fun onDraw(canvas: Canvas) {
        val d = Ui.dp(context, 1).toFloat()
        val r = 3.6f * d
        val t = (System.nanoTime() - start) / 1e9f
        for (i in 0 until 3) {
            val ph = (t * 2.4f - i * 0.38f)
            val lift = Math.max(0.0, Math.sin(ph * Math.PI)).toFloat()
            paint.color = if (i == 1) Fx.INDIGO else if (i == 0) 0xFF6366F1.toInt() else Fx.TEAL
            paint.alpha = (110 + 145 * lift).toInt()
            canvas.drawCircle(r + i * 4 * r, height / 2f - lift * 5 * d, r, paint)
        }
        if (running && isShown) postInvalidateOnAnimation()
    }
}

/** A soft ring that breathes with the voice level around the mic button. */
class PulseRing(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var level = 0f
        set(v) { field = field * 0.6f + v.coerceIn(0f, 1f) * 0.4f; invalidate() }
    var active = false
        set(v) { field = v; invalidate() }
    private val start = System.nanoTime()

    override fun onDraw(canvas: Canvas) {
        if (!active) return
        val t = (System.nanoTime() - start) / 1e9f
        val base = minOf(width, height) / 2f
        for (k in 0 until 2) {
            val p = ((t * 0.9f + k * 0.5f) % 1f)
            paint.style = Paint.Style.FILL
            paint.color = Fx.CORAL
            paint.alpha = ((1f - p) * (60 + 120 * level)).toInt().coerceIn(0, 255)
            canvas.drawCircle(width / 2f, height / 2f, base * (0.62f + 0.38f * p + 0.1f * level), paint)
        }
        if (isShown) postInvalidateOnAnimation()
    }
}
