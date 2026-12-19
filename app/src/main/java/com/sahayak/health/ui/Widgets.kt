package com.sahayak.health.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.sahayak.health.core.SymptomCheck

/** Healix's own small pieces: brand gradients, status chips, a trend chart and tab icons. */
object W {
    /** The brand gradient: navy into blue into teal, like the logo's "N". */
    fun brand(context: Context, radiusDp: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Fx.NAVY, Fx.INDIGO, Fx.TEAL)).apply {
            setCornerRadius(Ui.dp(context, radiusDp).toFloat())
        }

    fun card(context: Context, radiusDp: Int = 20): GradientDrawable = Ui.rounded(0xFFFFFFFF.toInt(), radiusDp, context, Fx.GLASS_LINE)

    enum class Status { GOOD, WATCH, URGENT, INFO }

    /** A status always shows a shape and words, not colour alone. */
    fun chip(context: Context, status: Status, text: String): TextView {
        val (fg, bg, shape) = when (status) {
            Status.GOOD -> Triple(Fx.GOOD, Fx.GOOD_BG, "●")
            Status.WATCH -> Triple(Fx.WATCH, Fx.WATCH_BG, "▲")
            Status.URGENT -> Triple(Fx.URGENT, Fx.URGENT_BG, "■")
            Status.INFO -> Triple(Fx.INFO, Fx.INFO_BG, "◆")
        }
        val t = TextView(context)
        t.text = "$shape  $text"
        t.textSize = 13f
        t.setTextColor(fg)
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        t.background = Ui.rounded(bg, 14, context)
        t.setPadding(Ui.dp(context, 10), Ui.dp(context, 4), Ui.dp(context, 10), Ui.dp(context, 4))
        return t
    }

    fun levelStatus(l: SymptomCheck.Level) = when (l) {
        SymptomCheck.Level.EMERGENCY -> Status.URGENT
        SymptomCheck.Level.DOCTOR_TODAY -> Status.URGENT
        SymptomCheck.Level.DOCTOR_SOON -> Status.WATCH
        SymptomCheck.Level.SELF_CARE -> Status.GOOD
    }

    fun text(context: Context, s: String, size: Float, color: Int = Fx.INK, medium: Boolean = false): TextView {
        val t = TextView(context)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (medium) t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        t.setLineSpacing(0f, 1.15f)
        return t
    }

    fun section(context: Context, s: String): TextView {
        val t = text(context, s, 18f, Fx.INK, medium = true)
        t.setPadding(Ui.dp(context, 2), Ui.dp(context, 22), 0, Ui.dp(context, 8))
        return t
    }

    /** A big, easy pill button. */
    fun pill(context: Context, label: String, primary: Boolean, onClick: () -> Unit): TextView {
        val b = TextView(context)
        b.text = label
        b.textSize = 16f
        b.gravity = Gravity.CENTER
        b.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        b.setTextColor(if (primary) 0xFFFFFFFF.toInt() else Fx.INDIGO)
        b.background = if (primary) Ui.rounded(Fx.INDIGO, 26, context) else Ui.rounded(0xFFFFFFFF.toInt(), 26, context, 0xFFB9D7EE.toInt())
        b.minHeight = Ui.dp(context, 50)
        b.setPadding(Ui.dp(context, 18), Ui.dp(context, 12), Ui.dp(context, 18), Ui.dp(context, 12))
        Fx.pressable(b)
        b.setOnClickListener { onClick() }
        return b
    }

    fun lp(w: Int, h: Int, top: Int = 0): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h).apply { topMargin = top }
}

/**
 * A small trend chart: readings placed by time, the usual range as a soft band behind,
 * readings outside the band drawn as triangles (shape, not only colour).
 */
class TrendView(context: Context) : View(context) {
    var points: List<Pair<Long, Double>> = emptyList()
    var band: Pair<Double, Double>? = null
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d; color = Fx.INDIGO; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Fx.INDIGO }
    private val off = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Fx.WATCH }
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2213795B }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE6ECF3.toInt(); strokeWidth = d }

    override fun onDraw(c: Canvas) {
        val pts = points.takeLast(20)
        val w = width.toFloat(); val h = height.toFloat(); val pad = 8 * d
        c.drawLine(pad, h - pad, w - pad, h - pad, grid)
        if (pts.isEmpty()) return
        var lo = pts.minOf { it.second }; var hi = pts.maxOf { it.second }
        band?.let { lo = minOf(lo, it.first); hi = maxOf(hi, it.second) }
        if (hi - lo < 1e-6) { hi += 1; lo -= 1 }
        val span = hi - lo; lo -= span * 0.1; hi += span * 0.1
        val t0 = pts.first().first; val t1 = pts.last().first
        fun x(t: Long) = if (t1 == t0) w / 2 else pad + (w - 2 * pad) * ((t - t0).toFloat() / (t1 - t0))
        fun y(v: Double) = (h - pad - (h - 2 * pad) * ((v - lo) / (hi - lo))).toFloat()
        band?.let { c.drawRect(RectF(pad, y(it.second), w - pad, y(it.first)), bandPaint) }
        if (pts.size > 1) {
            val p = Path()
            pts.forEachIndexed { i, (t, v) -> if (i == 0) p.moveTo(x(t), y(v)) else p.lineTo(x(t), y(v)) }
            c.drawPath(p, line)
        }
        for ((t, v) in pts) {
            val out = band?.let { v < it.first || v > it.second } ?: false
            if (out) {
                val cx = x(t); val cy = y(v); val r = 5 * d
                val tri = Path(); tri.moveTo(cx, cy - r); tri.lineTo(cx + r, cy + r * 0.8f); tri.lineTo(cx - r, cy + r * 0.8f); tri.close()
                c.drawPath(tri, off)
            } else c.drawCircle(x(t), y(v), 4 * d, dot)
        }
    }
}

/** Line icons for the bottom tabs, drawn in code. */
class TabIcon(context: Context, private val kind: Int) : View(context) {
    var on = false
        set(v) { field = v; invalidate() }
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.2f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    override fun onDraw(c: Canvas) {
        p.color = if (on) Fx.INDIGO else 0xFF7A879A.toInt()
        val s = minOf(width, height).toFloat(); val ox = (width - s) / 2; val oy = (height - s) / 2
        fun X(f: Float) = ox + s * f
        fun Y(f: Float) = oy + s * f
        val path = Path()
        when (kind) {
            HOME -> {
                path.moveTo(X(.18f), Y(.48f)); path.lineTo(X(.5f), Y(.2f)); path.lineTo(X(.82f), Y(.48f))
                path.moveTo(X(.27f), Y(.42f)); path.lineTo(X(.27f), Y(.8f)); path.lineTo(X(.73f), Y(.8f)); path.lineTo(X(.73f), Y(.42f))
                path.moveTo(X(.5f), Y(.52f)); path.lineTo(X(.5f), Y(.7f)); path.moveTo(X(.41f), Y(.61f)); path.lineTo(X(.59f), Y(.61f))
            }
            CHECKS -> {
                path.moveTo(X(.12f), Y(.52f)); path.lineTo(X(.32f), Y(.52f)); path.lineTo(X(.41f), Y(.3f)); path.lineTo(X(.52f), Y(.74f))
                path.lineTo(X(.61f), Y(.44f)); path.lineTo(X(.68f), Y(.52f)); path.lineTo(X(.88f), Y(.52f))
            }
            TRACK -> {
                path.moveTo(X(.18f), Y(.2f)); path.lineTo(X(.18f), Y(.82f)); path.lineTo(X(.84f), Y(.82f))
                path.moveTo(X(.28f), Y(.66f)); path.lineTo(X(.44f), Y(.48f)); path.lineTo(X(.58f), Y(.58f)); path.lineTo(X(.8f), Y(.3f))
            }
            ASK -> {
                c.drawRoundRect(RectF(X(.16f), Y(.2f), X(.84f), Y(.68f)), s * .14f, s * .14f, p)
                path.moveTo(X(.34f), Y(.68f)); path.lineTo(X(.3f), Y(.84f)); path.lineTo(X(.5f), Y(.68f))
                path.moveTo(X(.36f), Y(.44f)); path.lineTo(X(.64f), Y(.44f))
            }
        }
        c.drawPath(path, p)
    }

    companion object { const val HOME = 0; const val CHECKS = 1; const val TRACK = 2; const val ASK = 3 }
}

/**
 * The Healix mark while the assistant works: it turns with an ease-in-out swing and breathes
 * a little, then settles when [running] goes false.
 */
class LogoSpinner(context: Context) : View(context) {
    private val bmp: android.graphics.Bitmap? = try {
        android.graphics.BitmapFactory.decodeResource(resources, resources.getIdentifier("healix_mark", "drawable", context.packageName))
    } catch (_: Throwable) { null }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val start = System.nanoTime()
    var running = true
        set(v) { field = v; invalidate() }

    override fun onDraw(c: Canvas) {
        val b = bmp ?: return
        val t = (System.nanoTime() - start) / 1e9f
        val cycle = 1.6f
        val ph = (t % cycle) / cycle
        val ease = if (ph < 0.5f) 4 * ph * ph * ph else 1 - Math.pow((-2.0 * ph + 2), 3.0).toFloat() / 2
        val angle = if (running) ease * 360f else 0f
        val scale = if (running) 0.9f + 0.1f * Math.sin(t * 4.0).toFloat() else 1f
        val s = minOf(width, height) * scale
        c.save()
        c.rotate(angle, width / 2f, height / 2f)
        c.drawBitmap(b, null, RectF((width - s) / 2, (height - s) / 2, (width + s) / 2, (height + s) / 2), paint)
        c.restore()
        if (running && isShown) postInvalidateOnAnimation()
    }
}
