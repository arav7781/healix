package com.sahayak.health.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.sahayak.health.core.SymptomCheck

/**
 * Building blocks from Arav's Healix design: navy text on white and #F3F6FA, Poppins
 * headings, Inter body, 20-unit rounded white cards with a hairline border, navy main
 * buttons, outlined second buttons, and tinted icon tiles. Result levels always carry a
 * shape and words as well as a colour: circle = care at home, triangle = see a doctor,
 * square = emergency.
 */
object K {
    fun dp(c: Context, v: Int) = Ui.dp(c, v)
    fun dpf(c: Context, v: Float) = v * c.resources.displayMetrics.density

    // --- text -------------------------------------------------------------------------

    fun heading(c: Context, s: String, sp: Float, color: Int = Fx.INK): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sp
        t.setTextColor(color)
        t.typeface = Type.heading(c)
        t.setLineSpacing(0f, 1.12f)
        t.letterSpacing = -0.01f
        t.includeFontPadding = false
        return t
    }

    fun text(c: Context, s: String, sp: Float, color: Int = Fx.INK, bold: Boolean = false): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sp
        t.setTextColor(color)
        t.typeface = if (bold) Type.bold(c) else Type.body(c)
        t.setLineSpacing(0f, 1.18f)
        return t
    }

    /** Upper-case label like "SEE A DOCTOR SOON" or "YOUR HEALTH. OUR CARE." */
    fun eyebrow(c: Context, s: String, color: Int): TextView {
        val t = text(c, s.uppercase(), 12.5f, color, bold = true)
        t.letterSpacing = 0.08f
        return t
    }

    // --- surfaces ---------------------------------------------------------------------

    fun card(c: Context, radius: Int = 20, fill: Int = Color.WHITE, line: Int? = Fx.GLASS_LINE) = Ui.rounded(fill, radius, c, line)

    fun column(c: Context): LinearLayout = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun row(c: Context, gravity: Int = Gravity.CENTER_VERTICAL): LinearLayout =
        LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setGravity(gravity) }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, top: Int = 0) =
        LinearLayout.LayoutParams(w, h).apply { topMargin = top }

    fun weight(w: Float = 1f, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, start: Int = 0) =
        LinearLayout.LayoutParams(0, h, w).apply { marginStart = start }

    /** A tinted square with an icon, like the check tiles. */
    fun tile(c: Context, icon: Ic, fg: Int, bg: Int, box: Int = 40, size: Int = 22, radius: Int = 12): View =
        Icons.box(c, icon, fg, size, box, Ui.rounded(bg, radius, c)).also { it.layoutParams = LinearLayout.LayoutParams(dp(c, box), dp(c, box)) }

    fun logo(c: Context, size: Int): ImageView {
        val v = ImageView(c)
        v.setImageResource(c.resources.getIdentifier("healix_mark", "drawable", c.packageName))
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        v.layoutParams = LinearLayout.LayoutParams(dp(c, size), dp(c, size))
        return v
    }

    // --- buttons ----------------------------------------------------------------------

    private fun button(c: Context, label: String, icon: Ic?, fg: Int, bg: android.graphics.drawable.Drawable, height: Int, sp: Float, onClick: () -> Unit): LinearLayout {
        val b = row(c, Gravity.CENTER)
        b.background = bg
        b.minimumHeight = dp(c, height)
        b.setPadding(dp(c, 16), 0, dp(c, 16), 0)
        if (icon != null) b.addView(IconView(c, icon, fg), LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)).apply { marginEnd = dp(c, 10) })
        val t = text(c, label, sp, fg, bold = true)
        t.maxLines = 2
        t.gravity = Gravity.CENTER
        b.addView(t)
        b.contentDescription = label
        b.isClickable = true
        b.isFocusable = true
        Fx.pressable(b)
        b.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        b.layoutParams = lp(h = dp(c, height))
        return b
    }

    fun primary(c: Context, label: String, icon: Ic? = null, height: Int = 56, onClick: () -> Unit) =
        button(c, label, icon, Color.WHITE, Ui.rounded(Fx.NAVY, 16, c), height, 16f, onClick)

    fun secondary(c: Context, label: String, icon: Ic? = null, height: Int = 56, onClick: () -> Unit) =
        button(c, label, icon, Fx.INK, Ui.rounded(Color.WHITE, 16, c, Fx.FIELD), height, 16f, onClick)

    fun danger(c: Context, label: String, icon: Ic? = null, height: Int = 64, onClick: () -> Unit) =
        button(c, label, icon, Color.WHITE, Ui.rounded(Fx.RED, 18, c), height, 19f, onClick).also { (it.getChildAt(it.childCount - 1) as TextView).typeface = Type.heading(c) }

    /** A small outlined action like "Copy" or "Taken". */
    fun small(c: Context, label: String, icon: Ic? = null, onClick: () -> Unit) =
        button(c, label, icon, Fx.INK, Ui.rounded(Color.WHITE, 12, c, Fx.FIELD), 46, 15f, onClick)

    fun link(c: Context, label: String, onClick: () -> Unit): TextView {
        val t = text(c, label, 15f, Fx.INDIGO, bold = true)
        t.setPadding(dp(c, 4), dp(c, 10), dp(c, 4), dp(c, 10))
        t.setOnClickListener { onClick() }
        return t
    }

    fun iconButton(c: Context, icon: Ic, desc: String, fg: Int = Fx.INK, bg: android.graphics.drawable.Drawable? = null, size: Int = 44, onClick: () -> Unit): View {
        val b = Icons.box(c, icon, fg, 22, size, bg)
        b.contentDescription = desc
        b.isClickable = true
        Fx.pressable(b)
        b.setOnClickListener { onClick() }
        b.layoutParams = LinearLayout.LayoutParams(dp(c, size), dp(c, size))
        return b
    }

    /** The red SOS pill from the header. */
    fun sos(c: Context, desc: String, onClick: () -> Unit): TextView {
        val t = text(c, "SOS", 14f, Fx.URGENT, bold = true)
        t.letterSpacing = 0.04f
        t.gravity = Gravity.CENTER
        t.background = Ui.rounded(Fx.URGENT_BG, 20, c, Fx.RED_LINE)
        t.setPadding(dp(c, 14), 0, dp(c, 14), 0)
        t.contentDescription = desc
        Fx.pressable(t)
        t.setOnClickListener { onClick() }
        t.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 40))
        return t
    }

    /** A soft chip ("Headache", "For 2 days"). */
    fun chip(c: Context, s: String, fg: Int = Fx.SUB2, bg: Int = Fx.CANVAS): TextView {
        val t = text(c, s, 13f, fg, bold = true)
        t.background = Ui.rounded(bg, 16, c)
        t.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7))
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        return t
    }

    /** The NEW badge on a check. */
    fun badge(c: Context, s: String): TextView {
        val t = text(c, s, 11f, Fx.GOOD, bold = true)
        t.letterSpacing = 0.04f
        t.background = Ui.rounded(Fx.GOOD_BG, 6, c)
        t.setPadding(dp(c, 7), dp(c, 2), dp(c, 7), dp(c, 2))
        return t
    }

    /** Page dots: the current page is a 24-unit pill. */
    fun dots(c: Context, count: Int, current: Int): LinearLayout {
        val r = row(c, Gravity.CENTER)
        for (i in 0 until count) {
            val v = View(c)
            v.background = Ui.rounded(if (i == current) Fx.INDIGO else Fx.DOT, 4, c)
            r.addView(v, LinearLayout.LayoutParams(dp(c, if (i == current) 24 else 8), dp(c, 8)).apply { if (i > 0) marginStart = dp(c, 6) })
        }
        r.contentDescription = "Page ${current + 1} of $count"
        return r
    }

    /** A thin progress bar. */
    class Bar(c: Context, private val track: Int = 0xFFE6ECF4.toInt(), private val fill: Int = Fx.INDIGO) : View(c) {
        var fraction = 0f
            set(v) { field = v.coerceIn(0f, 1f); invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(cv: Canvas) {
            val h = height.toFloat(); val r = h / 2
            p.color = track; cv.drawRoundRect(RectF(0f, 0f, width.toFloat(), h), r, r, p)
            if (fraction > 0f) { p.color = fill; cv.drawRoundRect(RectF(0f, 0f, maxOf(h, width * fraction), h), r, r, p) }
        }
    }

    /** "today", "yesterday", "3 days ago", "last week" or a date. */
    fun ago(at: Long, hindi: Boolean): String {
        val day = 86_400_000L
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0)
        val start = cal.timeInMillis
        val days = if (at >= start) 0 else ((start - at) / day + 1).toInt()
        return when {
            days == 0 -> if (hindi) "आज" else "today"
            days == 1 -> if (hindi) "कल" else "yesterday"
            days < 7 -> if (hindi) "$days दिन पहले" else "$days days ago"
            days < 14 -> if (hindi) "पिछले हफ़्ते" else "last week"
            else -> java.text.SimpleDateFormat("d MMM", java.util.Locale("en", "IN")).format(java.util.Date(at))
        }
    }

    // --- colours for each check (from the design's tiles) --------------------------------

    fun tint(key: String): Pair<Int, Int> = when (key) {
        "pulse_finger", "hrv", "pulse_face" -> Fx.RED to Fx.URGENT_BG
        "walk_test" -> Fx.INDIGO to Fx.INFO_BG
        "balance", "sit_to_stand" -> Fx.TEAL to Fx.GOOD_BG
        "steadiness" -> Fx.PURPLE to Fx.PURPLE_BG
        "tapping" -> Fx.AMBER to Fx.AMBER_BG
        "reaction" -> Fx.CYAN to Fx.CYAN_BG
        "near_vision" -> Fx.PURPLE to Fx.PURPLE_BG
        else -> Fx.INDIGO to Fx.INFO_BG
    }

    // --- result levels --------------------------------------------------------------------

    class LevelLook(val fg: Int, val bg: Int, val line: Int, val shapeFill: Int, val shapeLine: Int, val label: String, val titleColor: Int, val bodyColor: Int)

    fun look(l: SymptomCheck.Level, hindi: Boolean): LevelLook = when (l) {
        SymptomCheck.Level.SELF_CARE -> LevelLook(0xFF0B6B40.toInt(), Fx.GOOD_BG, 0xFF9FD9C8.toInt(), 0xFF1E9E62.toInt(), 0xFF0B6B40.toInt(),
            if (hindi) "घर पर देखभाल" else "Care at home", 0xFF0A3D2E.toInt(), 0xFF1F4A3C.toInt())
        SymptomCheck.Level.DOCTOR_SOON -> LevelLook(Fx.WATCH, Fx.WATCH_BG, Fx.AMBER_LINE, 0xFFE59A12.toInt(), Fx.WATCH,
            if (hindi) "जल्द डॉक्टर को दिखाएँ" else "See a doctor soon", 0xFF3D2600.toInt(), 0xFF4A3412.toInt())
        SymptomCheck.Level.DOCTOR_TODAY -> LevelLook(Fx.URGENT, Fx.URGENT_BG, Fx.RED_LINE, Fx.RED, Fx.URGENT,
            if (hindi) "आज डॉक्टर को दिखाएँ" else "See a doctor today", 0xFF4A0E0E.toInt(), 0xFF5A1F1F.toInt())
        SymptomCheck.Level.EMERGENCY -> LevelLook(Fx.URGENT, Fx.URGENT_BG, Fx.RED_LINE, Fx.RED, Fx.URGENT,
            if (hindi) "इमरजेंसी" else "Emergency", 0xFF4A0E0E.toInt(), 0xFF5A1F1F.toInt())
    }

    /** The level's shape: circle (care at home), triangle (doctor) or square (emergency). */
    class Shape(c: Context, var level: SymptomCheck.Level, private val big: Boolean = false) : View(c) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        override fun onDraw(cv: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
            val lk = look(level, false)
            fill.color = lk.shapeFill; line.color = lk.shapeLine; line.strokeWidth = (if (big) 2.5f else 1.2f) * d
            when (level) {
                SymptomCheck.Level.SELF_CARE -> { cv.drawCircle(w / 2, h / 2, minOf(w, h) / 2 - line.strokeWidth, fill); cv.drawCircle(w / 2, h / 2, minOf(w, h) / 2 - line.strokeWidth, line) }
                SymptomCheck.Level.DOCTOR_SOON -> {
                    val p = Path(); val m = line.strokeWidth
                    p.moveTo(w / 2, m); p.lineTo(w - m, h - m); p.lineTo(m, h - m); p.close()
                    cv.drawPath(p, fill); cv.drawPath(p, line)
                }
                else -> {
                    val m = line.strokeWidth; val r = minOf(w, h) * 0.14f
                    cv.drawRoundRect(RectF(m, m, w - m, h - m), r, r, fill); cv.drawRoundRect(RectF(m, m, w - m, h - m), r, r, line)
                }
            }
            if (big && level != SymptomCheck.Level.SELF_CARE) {
                // A white "!" inside the triangle or square.
                val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 4 * d * w / dpf(context, 56f); strokeCap = Paint.Cap.ROUND }
                val top = if (level == SymptomCheck.Level.DOCTOR_SOON) h * 0.38f else h * 0.26f
                val bottom = if (level == SymptomCheck.Level.DOCTOR_SOON) h * 0.62f else h * 0.58f
                cv.drawLine(w / 2, top, w / 2, bottom, wp)
                wp.style = Paint.Style.FILL
                cv.drawCircle(w / 2, if (level == SymptomCheck.Level.DOCTOR_SOON) h * 0.76f else h * 0.74f, wp.strokeWidth * 0.65f, wp)
            }
        }
    }
}
