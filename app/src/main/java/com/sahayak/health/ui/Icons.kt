package com.sahayak.health.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/**
 * Healix's icon set: simple line icons drawn on a 24-unit grid, 2-unit rounded strokes
 * (the common style of open icon sets), so they stay sharp at any size and take any colour.
 * No emoji anywhere in the app.
 */
enum class Ic {
    MIC, SEND, STOP, PLUS, CLOSE, BACK, CHEVRON, GEAR, HEART, PULSE, LUNGS, WALK, CHAIR, BALANCE, HAND, TAP, BOLT, EYE,
    FACE, CROSS, CHART, CLOCK, PILL, DUMBBELL, CAMERA, LOCK, ALERT, CHECK, COPY, INFO, SHIELD, CHAT, HOME, SPEAKER, SPARK, PHONE
}

class IconView(context: Context, var icon: Ic, color: Int = Fx.INDIGO) : View(context) {
    var color: Int = color
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 24f
        c.save()
        c.translate((width - 24 * s) / 2, (height - 24 * s) / 2)
        c.scale(s, s)
        p.strokeWidth = 2f
        p.color = color
        fill.color = color
        Icons.draw(c, icon, p, fill)
        c.restore()
    }
}

object Icons {
    /** A centred icon of [sizeDp], inside a box that can take a background. */
    fun box(context: Context, icon: Ic, color: Int, sizeDp: Int, boxDp: Int, bg: android.graphics.drawable.Drawable? = null): FrameLayout {
        val f = FrameLayout(context)
        if (bg != null) f.background = bg
        val v = IconView(context, icon, color)
        f.addView(v, FrameLayout.LayoutParams(Ui.dp(context, sizeDp), Ui.dp(context, sizeDp), Gravity.CENTER))
        f.minimumWidth = Ui.dp(context, boxDp); f.minimumHeight = Ui.dp(context, boxDp)
        return f
    }

    private fun path(vararg pts: Float): Path {
        val p = Path()
        p.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) { p.lineTo(pts[i], pts[i + 1]); i += 2 }
        return p
    }

    fun draw(c: Canvas, ic: Ic, p: Paint, fill: Paint) {
        when (ic) {
            Ic.MIC -> {
                c.drawRoundRect(RectF(9f, 3f, 15f, 14f), 3f, 3f, p)
                val arc = Path(); arc.addArc(RectF(5.5f, 6.5f, 18.5f, 17.5f), 0f, 180f); c.drawPath(arc, p)
                c.drawLine(12f, 17.5f, 12f, 21f, p); c.drawLine(9f, 21f, 15f, 21f, p)
            }
            Ic.SEND -> { c.drawLine(12f, 19f, 12f, 5f, p); c.drawPath(path(6f, 11f, 12f, 5f, 18f, 11f), p) }
            Ic.STOP -> c.drawRoundRect(RectF(7f, 7f, 17f, 17f), 2f, 2f, fill)
            Ic.PLUS -> { c.drawLine(12f, 5f, 12f, 19f, p); c.drawLine(5f, 12f, 19f, 12f, p) }
            Ic.CLOSE -> { c.drawLine(6f, 6f, 18f, 18f, p); c.drawLine(18f, 6f, 6f, 18f, p) }
            Ic.BACK -> { c.drawLine(19f, 12f, 5f, 12f, p); c.drawPath(path(11f, 6f, 5f, 12f, 11f, 18f), p) }
            Ic.CHEVRON -> c.drawPath(path(9f, 6f, 15f, 12f, 9f, 18f), p)
            Ic.GEAR -> {
                c.drawCircle(12f, 12f, 3f, p)
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    c.drawLine((12 + 6.2 * Math.cos(a)).toFloat(), (12 + 6.2 * Math.sin(a)).toFloat(),
                        (12 + 8.6 * Math.cos(a)).toFloat(), (12 + 8.6 * Math.sin(a)).toFloat(), p)
                }
                c.drawCircle(12f, 12f, 6.2f, p)
            }
            Ic.HEART -> {
                val h = Path()
                h.moveTo(12f, 20f)
                h.cubicTo(5f, 15f, 3f, 11.5f, 3f, 8.5f); h.cubicTo(3f, 5.5f, 5.5f, 4f, 7.6f, 4f); h.cubicTo(9.6f, 4f, 11f, 5.2f, 12f, 6.8f)
                h.cubicTo(13f, 5.2f, 14.4f, 4f, 16.4f, 4f); h.cubicTo(18.5f, 4f, 21f, 5.5f, 21f, 8.5f); h.cubicTo(21f, 11.5f, 19f, 15f, 12f, 20f)
                c.drawPath(h, p)
            }
            Ic.PULSE -> c.drawPath(path(2f, 12f, 7f, 12f, 9.5f, 6f, 13.5f, 18f, 16f, 12f, 22f, 12f), p)
            Ic.LUNGS -> {
                c.drawLine(12f, 3f, 12f, 11f, p)
                c.drawPath(path(12f, 11f, 9f, 13f), p); c.drawPath(path(12f, 11f, 15f, 13f), p)
                val l = Path(); l.moveTo(9f, 7.5f); l.cubicTo(5f, 8f, 3.5f, 13f, 3.5f, 17f); l.cubicTo(3.5f, 19.5f, 5f, 20.5f, 7f, 20f); l.cubicTo(9f, 19.5f, 9.5f, 18f, 9.5f, 16f); l.lineTo(9.5f, 8f); c.drawPath(l, p)
                val r = Path(); r.moveTo(15f, 7.5f); r.cubicTo(19f, 8f, 20.5f, 13f, 20.5f, 17f); r.cubicTo(20.5f, 19.5f, 19f, 20.5f, 17f, 20f); r.cubicTo(15f, 19.5f, 14.5f, 18f, 14.5f, 16f); r.lineTo(14.5f, 8f); c.drawPath(r, p)
            }
            Ic.WALK -> {
                c.drawCircle(13.5f, 4.5f, 1.8f, fill)
                c.drawPath(path(9f, 21f, 11f, 15f, 13.5f, 17f, 14.5f, 21f), p)
                c.drawPath(path(11f, 15f, 12f, 9f, 15f, 12f, 17.5f, 12.5f), p)
                c.drawPath(path(12f, 9f, 9f, 10.5f, 7.5f, 13.5f), p)
            }
            Ic.CHAIR -> {
                c.drawPath(path(7f, 3f, 7f, 13f, 17f, 13f, 17f, 21f), p)
                c.drawLine(7f, 13f, 7f, 21f, p); c.drawLine(7f, 8f, 13f, 8f, p)
            }
            Ic.BALANCE -> {
                c.drawLine(12f, 4f, 12f, 20f, p); c.drawLine(8f, 20f, 16f, 20f, p); c.drawLine(4f, 7f, 20f, 7f, p)
                c.drawPath(path(4f, 7f, 2f, 13f, 6f, 13f, 4f, 7f), p); c.drawPath(path(20f, 7f, 18f, 13f, 22f, 13f, 20f, 7f), p)
            }
            Ic.HAND -> {
                val h = Path()
                h.moveTo(7f, 13f); h.lineTo(7f, 6.5f); h.cubicTo(7f, 5f, 9f, 5f, 9f, 6.5f); h.lineTo(9f, 11f)
                h.moveTo(9f, 5.5f); h.cubicTo(9f, 4f, 11f, 4f, 11f, 5.5f); h.lineTo(11f, 11f)
                h.moveTo(11f, 6f); h.cubicTo(11f, 4.5f, 13f, 4.5f, 13f, 6f); h.lineTo(13f, 11f)
                h.moveTo(13f, 8f); h.cubicTo(13f, 6.5f, 15f, 6.5f, 15f, 8f); h.lineTo(15f, 14f)
                h.cubicTo(15f, 18.5f, 12.5f, 21f, 10f, 21f); h.cubicTo(7.5f, 21f, 6f, 19.5f, 5f, 17.5f); h.lineTo(3.8f, 14.5f)
                h.cubicTo(3.3f, 13f, 5f, 12.2f, 5.8f, 13.3f); h.lineTo(7f, 15f)
                c.drawPath(h, p)
                c.drawPath(path(18f, 7f, 20f, 9f, 18f, 11f), p)
            }
            Ic.TAP -> {
                c.drawCircle(10f, 8f, 4.5f, p)
                c.drawPath(path(10f, 8f, 10f, 15f), p)
                c.drawPath(path(10f, 15f, 8.5f, 13.8f, 7f, 14.5f, 10f, 20f, 17f, 20f, 18f, 14f, 13.5f, 12.5f, 12f, 12.5f, 12f, 8f), p)
            }
            Ic.BOLT -> c.drawPath(path(13f, 2.5f, 5f, 13.5f, 11.5f, 13.5f, 10.5f, 21.5f, 19f, 10.5f, 12.5f, 10.5f, 13f, 2.5f), p)
            Ic.EYE -> {
                val e = Path(); e.moveTo(2f, 12f); e.cubicTo(5f, 6f, 9f, 5f, 12f, 5f); e.cubicTo(15f, 5f, 19f, 6f, 22f, 12f)
                e.cubicTo(19f, 18f, 15f, 19f, 12f, 19f); e.cubicTo(9f, 19f, 5f, 18f, 2f, 12f); c.drawPath(e, p)
                c.drawCircle(12f, 12f, 3f, p)
            }
            Ic.FACE -> {
                c.drawCircle(12f, 12f, 9f, p); c.drawCircle(9f, 10f, 0.9f, fill); c.drawCircle(15f, 10f, 0.9f, fill)
                val m = Path(); m.addArc(RectF(8f, 10f, 16f, 17f), 20f, 140f); c.drawPath(m, p)
            }
            Ic.CROSS -> {
                c.drawPath(path(9.5f, 3f, 14.5f, 3f, 14.5f, 9.5f, 21f, 9.5f, 21f, 14.5f, 14.5f, 14.5f, 14.5f, 21f, 9.5f, 21f, 9.5f, 14.5f,
                    3f, 14.5f, 3f, 9.5f, 9.5f, 9.5f, 9.5f, 3f), p)
            }
            Ic.CHART -> { c.drawPath(path(3f, 3f, 3f, 21f, 21f, 21f), p); c.drawPath(path(7f, 16f, 11f, 11f, 14f, 14f, 20f, 7f), p) }
            Ic.CLOCK -> { c.drawCircle(12f, 13f, 8f, p); c.drawPath(path(12f, 9f, 12f, 13f, 15f, 15f), p); c.drawLine(4f, 4.5f, 7f, 2.5f, p); c.drawLine(20f, 4.5f, 17f, 2.5f, p) }
            Ic.PILL -> {
                c.save(); c.rotate(-45f, 12f, 12f)
                c.drawRoundRect(RectF(3.5f, 8.5f, 20.5f, 15.5f), 3.5f, 3.5f, p); c.drawLine(12f, 8.5f, 12f, 15.5f, p)
                c.restore()
            }
            Ic.DUMBBELL -> {
                c.drawLine(7f, 12f, 17f, 12f, p)
                c.drawRoundRect(RectF(3.5f, 7.5f, 7f, 16.5f), 1.2f, 1.2f, p); c.drawRoundRect(RectF(17f, 7.5f, 20.5f, 16.5f), 1.2f, 1.2f, p)
            }
            Ic.CAMERA -> {
                c.drawPath(path(3f, 8f, 3f, 19f, 21f, 19f, 21f, 8f, 16.5f, 8f, 15f, 5f, 9f, 5f, 7.5f, 8f, 3f, 8f), p)
                c.drawCircle(12f, 13f, 3.5f, p)
            }
            Ic.LOCK -> { c.drawRoundRect(RectF(5f, 11f, 19f, 21f), 2f, 2f, p); val a = Path(); a.moveTo(8f, 11f); a.lineTo(8f, 8f); a.cubicTo(8f, 3f, 16f, 3f, 16f, 8f); a.lineTo(16f, 11f); c.drawPath(a, p) }
            Ic.ALERT -> { c.drawPath(path(12f, 3f, 22f, 20f, 2f, 20f, 12f, 3f), p); c.drawLine(12f, 9.5f, 12f, 14f, p); c.drawCircle(12f, 17f, 0.6f, fill) }
            Ic.CHECK -> c.drawPath(path(4.5f, 12.5f, 9.5f, 17.5f, 19.5f, 6.5f), p)
            Ic.COPY -> { c.drawRoundRect(RectF(8f, 8f, 20f, 20f), 2f, 2f, p); c.drawPath(path(16f, 8f, 16f, 4f, 4f, 4f, 4f, 16f, 8f, 16f), p) }
            Ic.INFO -> { c.drawCircle(12f, 12f, 9f, p); c.drawLine(12f, 11f, 12f, 16.5f, p); c.drawCircle(12f, 7.8f, 0.6f, fill) }
            Ic.SHIELD -> { val s = Path(); s.moveTo(12f, 3f); s.lineTo(20f, 6f); s.lineTo(20f, 12f); s.cubicTo(20f, 16.5f, 16.5f, 19.5f, 12f, 21f); s.cubicTo(7.5f, 19.5f, 4f, 16.5f, 4f, 12f); s.lineTo(4f, 6f); s.close(); c.drawPath(s, p); c.drawPath(path(8.5f, 12f, 11f, 14.5f, 15.5f, 9.5f), p) }
            Ic.CHAT -> { c.drawRoundRect(RectF(3f, 4f, 21f, 16f), 3f, 3f, p); c.drawPath(path(8f, 16f, 7f, 20.5f, 12.5f, 16f), p) }
            Ic.HOME -> { c.drawPath(path(3f, 11f, 12f, 3.5f, 21f, 11f), p); c.drawPath(path(5.5f, 9.5f, 5.5f, 20f, 18.5f, 20f, 18.5f, 9.5f), p); c.drawLine(12f, 11.5f, 12f, 17f, p); c.drawLine(9.2f, 14.2f, 14.8f, 14.2f, p) }
            Ic.SPEAKER -> { c.drawPath(path(3f, 9.5f, 7f, 9.5f, 12f, 5f, 12f, 19f, 7f, 14.5f, 3f, 14.5f, 3f, 9.5f), p); val a = Path(); a.addArc(RectF(11f, 7.5f, 19f, 16.5f), -50f, 100f); c.drawPath(a, p) }
            Ic.SPARK -> c.drawPath(path(12f, 2.5f, 14f, 10f, 21.5f, 12f, 14f, 14f, 12f, 21.5f, 10f, 14f, 2.5f, 12f, 10f, 10f, 12f, 2.5f), p)
            Ic.PHONE -> { val h = Path(); h.moveTo(5f, 3.5f); h.lineTo(9f, 3.5f); h.lineTo(10.5f, 8f); h.lineTo(8f, 9.5f); h.cubicTo(9.2f, 12f, 12f, 14.8f, 14.5f, 16f); h.lineTo(16f, 13.5f); h.lineTo(20.5f, 15f); h.lineTo(20.5f, 19f); h.cubicTo(20.5f, 20f, 19.5f, 21f, 18.5f, 20.8f); h.cubicTo(10.5f, 20f, 4f, 13.5f, 3.2f, 5.5f); h.cubicTo(3f, 4.5f, 4f, 3.5f, 5f, 3.5f); c.drawPath(h, p) }
        }
    }
}
