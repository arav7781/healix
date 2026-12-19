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
    FACE, CROSS, CHART, CLOCK, PILL, DUMBBELL, CAMERA, LOCK, ALERT, CHECK, COPY, INFO, SHIELD, CHAT, HOME, SPEAKER, SPARK, PHONE,
    HEART_PULSE, STETHO, SLIDERS, CLIPBOARD, FILE, ARROW, SHARE, PIN, USERS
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

    /** Icons from Arav's design, as SVG data (see [Svg]). */
    private val SPECS: Map<Ic, String> = mapOf(
        Ic.HEART to "p:M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z",
        Ic.HEART_PULSE to "p:M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z|p:M3.22 12H9.5l.5-1 2 4.5 2-7 1.5 3.5h5.27",
        Ic.PULSE to "p:M22 12h-4l-3 9L9 3l-3 9H2",
        Ic.WALK to "c:13,4,2|p:m7 21 3-6 3 2v5M8 11l2-4 4 1 3 3M10 7 7 9v3",
        Ic.BALANCE to "c:12,4.5,2|p:m9 21 3-7 3 7M5 9l7 2 7-2M12 11v3",
        Ic.HAND to "p:M18 11V6a2 2 0 0 0-4 0M14 10V4a2 2 0 0 0-4 0v2M10 10.5V6a2 2 0 0 0-4 0v8|p:M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-6-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15",
        Ic.TAP to "p:M10 9.5V4a2 2 0 0 0-4 0v10|p:M18 11v-1a2 2 0 0 0-4 0M14 10V9a2 2 0 0 0-4 0v1M18 11a2 2 0 1 1 4 0v3a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-6-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15",
        Ic.BOLT to "p:M13 2 3 14h9l-1 8 10-12h-9l1-8z",
        Ic.PILL to "p:m10.5 20.5 10-10a4.95 4.95 0 1 0-7-7l-10 10a4.95 4.95 0 1 0 7 7Z|p:m8.5 8.5 7 7",
        Ic.CHAT to "p:M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z",
        Ic.MIC to "r:9,2,6,12,3|p:M19 10v1a7 7 0 0 1-14 0v-1M12 18v4",
        Ic.HOME to "p:M3 10.5 12 3l9 7.5|p:M5 9.5V20a1 1 0 0 0 1 1h4v-6h4v6h4a1 1 0 0 0 1-1V9.5",
        Ic.CLIPBOARD to "r:8,2,8,4,1|p:M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2M9 12h6M9 16h4",
        Ic.CLOSE to "p:M18 6 6 18M6 6l12 12",
        Ic.SPEAKER to "p:M11 5 6 9H2v6h4l5 4V5zM15.54 8.46a5 5 0 0 1 0 7.07M19.07 4.93a10 10 0 0 1 0 14.14",
        Ic.CHECK to "p:M20 6 9 17l-5-5",
        Ic.STOP to "f:r:5,5,14,14,2",
        Ic.INFO to "c:12,12,10|p:M12 16v-4M12 8h.01",
        Ic.CHEVRON to "p:m9 18 6-6-6-6",
        Ic.PHONE to "p:M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72c.13.96.36 1.9.7 2.81a2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45c.91.34 1.85.57 2.81.7A2 2 0 0 1 22 16.92z",
        Ic.PIN to "p:M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z|c:12,10,3",
        Ic.USERS to "c:9,7,4|p:M3 21v-2a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v2M16 3.13a4 4 0 0 1 0 7.75M21 21v-2a4 4 0 0 0-3-3.85",
        Ic.SLIDERS to "p:M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6",
        Ic.STETHO to "p:M11 2v2M5 2v2M5 3H4a2 2 0 0 0-2 2v4a6 6 0 0 0 12 0V5a2 2 0 0 0-2-2h-1|p:M8 15a6 6 0 0 0 12 0v-3|c:20,10,2",
        Ic.ARROW to "p:M5 12h14M12 5l7 7-7 7",
        Ic.BACK to "p:M19 12H5M12 19l-7-7 7-7",
        Ic.COPY to "r:9,9,13,13,2|p:M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1",
        Ic.ALERT to "p:m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3|p:M12 9v4M12 17h.01",
        Ic.FILE to "p:M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z|p:M14 2v4a2 2 0 0 0 2 2h4M10 13H8M16 17H8",
        Ic.SHARE to "p:m22 2-7 20-4-9-9-4Z|p:M22 2 11 13",
        Ic.PLUS to "p:M12 5v14M5 12h14",
        Ic.SEND to "p:m5 12 7-7 7 7|p:M12 19V5",
        Ic.EYE to "p:M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z|c:12,12,3",
        Ic.CAMERA to "p:M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z|c:12,13,3",
        Ic.LOCK to "r:3,11,18,11,2|p:M7 11V7a5 5 0 0 1 10 0v4",
        Ic.CLOCK to "c:12,12,10|p:M12 6v6l4 2",
        Ic.CHART to "p:M3 3v18h18|p:m19 9-5 5-4-4-3 3",
        Ic.SHIELD to "p:M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10|p:m9 12 2 2 4-4"
    )

    fun draw(c: Canvas, ic: Ic, p: Paint, fill: Paint) {
        val spec = SPECS[ic]
        if (spec != null) {
            for (sh in Svg.shapes(spec)) c.drawPath(sh.path, if (sh.filled) fill else p)
            return
        }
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
            else -> {}
        }
    }
}
