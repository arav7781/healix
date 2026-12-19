package com.sahayak.health.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Small helpers for building screens in code with plain Android views.
 * (No Jetpack libraries: the app depends on nothing but Android itself.)
 */
object Ui {
    // Healix theme, from the logo: deep navy, ocean blue, sky, teal and leaf green.
    const val ACCENT = 0xFF1670E0.toInt()      // Healix blue (white text on it passes WCAG AA)
    const val ACCENT_LIGHT = 0xFFE3F1FD.toInt()
    const val CARD = 0xFFF3F6FA.toInt()
    const val TEXT = 0xFF0A2A66.toInt()
    const val MUTED = 0xFF4F5F78.toInt()
    const val DANGER = 0xFFC42B2B.toInt()
    const val DANGER_LIGHT = 0xFFFDECEC.toInt()
    const val USER_BUBBLE = 0xFF0A2A66.toInt()
    const val NAVY = 0xFF0A2A66.toInt()
    const val SAFFRON = 0xFF1670E0.toInt()   // graph line (Healix teal)

    fun dp(context: Context, v: Int): Int = (v * context.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(color: Int, radiusDp: Int, context: Context, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            setCornerRadius(dp(context, radiusDp).toFloat())
            if (stroke != null) setStroke(dp(context, 1), stroke)
        }

    /** Fast start, gentle stop (same curve as Android's DecelerateInterpolator). */
    fun decelerate(factor: Float): android.animation.TimeInterpolator =
        android.animation.TimeInterpolator { t -> (1.0 - Math.pow(1.0 - t, 2.0 * factor)).toFloat() }

    /** Goes a little past the end and settles back (like OvershootInterpolator). */
    fun overshoot(tension: Float): android.animation.TimeInterpolator =
        android.animation.TimeInterpolator { x ->
            val t = x - 1f
            t * t * ((tension + 1) * t + tension) + 1f
        }

    fun copy(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "Copied. Paste it into Claude Code or a message.", Toast.LENGTH_SHORT).show()
    }
}

fun Double.f1(): String = String.format(java.util.Locale.US, "%.1f", this)
fun Double.f2(): String = String.format(java.util.Locale.US, "%.2f", this)

/** A scrolling page: a vertical column with helpers to add text, buttons and cards. */
open class Column(val context: Context, val target: LinearLayout) {
    fun dp(v: Int) = Ui.dp(context, v)

    fun add(v: View, topMarginDp: Int = 6): View {
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(topMarginDp)
        target.addView(v, lp)
        return v
    }

    fun clear() = target.removeAllViews()

    fun title(text: String): TextView = text(text, 24f, color = Ui.TEXT).also { it.typeface = Type.heading(context) }

    fun heading(text: String): TextView = text(text, 17f, color = Ui.TEXT).also { it.typeface = Type.heading(context); (it.layoutParams as LinearLayout.LayoutParams).topMargin = dp(12) }

    fun text(text: String, sizeSp: Float = 16f, bold: Boolean = false, color: Int = Ui.TEXT): TextView {
        val t = TextView(context)
        t.text = text
        t.textSize = sizeSp
        t.setTextColor(color)
        t.setLineSpacing(0f, 1.15f)
        t.typeface = if (bold) Type.bold(context) else Type.body(context)
        add(t)
        return t
    }

    fun muted(text: String): TextView = text(text, 14f, color = Ui.MUTED)

    /** Text people may want to copy, like a command. Long-press selects it. */
    fun code(text: String): TextView {
        val t = text(text, 14f)
        t.typeface = Typeface.MONOSPACE
        t.setTextIsSelectable(true)
        t.background = Ui.rounded(0xFFE9ECEB.toInt(), 8, context)
        t.setPadding(dp(10), dp(8), dp(10), dp(8))
        return t
    }

    fun button(label: String, primary: Boolean = true, onClick: () -> Unit): Button {
        val b = Button(context)
        b.text = label
        b.setAllCaps(false)
        b.textSize = 16f
        b.minHeight = dp(56)
        b.stateListAnimator = null
        b.elevation = 0f
        b.typeface = Type.bold(context)
        b.setTextColor(if (primary) Color.WHITE else Ui.TEXT)
        b.background = if (primary) Ui.rounded(Ui.NAVY, 16, context) else Ui.rounded(Color.WHITE, 16, context, Fx.FIELD)
        Fx.pressable(b)
        b.setOnClickListener { onClick() }
        add(b, 12)
        return b
    }

    /** A rounded card with an optional heading; returns a column for its contents. */
    fun card(heading: String? = null, color: Int = Ui.CARD): Column {
        val box = LinearLayout(context)
        box.orientation = LinearLayout.VERTICAL
        box.background = if (color == Color.WHITE) Ui.rounded(color, 20, context, Fx.GLASS_LINE) else Ui.rounded(color, 20, context)
        box.setPadding(dp(18), dp(14), dp(18), dp(18))
        add(box, 12)
        val c = Column(context, box)
        if (heading != null) c.heading(heading)
        return c
    }

    /** A label on the left and a value on the right. Returns the value view. */
    fun stat(label: String, value: String): TextView {
        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        val l = TextView(context)
        l.text = label
        l.textSize = 15f
        l.setTextColor(Ui.MUTED)
        val v = TextView(context)
        v.text = value
        v.textSize = 15f
        v.setTextColor(Ui.TEXT)
        v.setTypeface(v.typeface, Typeface.BOLD)
        v.gravity = Gravity.END
        row.addView(l, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        add(row, 4)
        return v
    }

    /** A row of choices where one is picked (like radio buttons, but big and easy to tap). */
    fun <T> choices(options: List<Pair<String, T>>, selected: T, onPick: (T) -> Unit): LinearLayout {
        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        val views = mutableListOf<TextView>()
        fun paint(sel: T) {
            options.forEachIndexed { i, (_, value) ->
                val on = value == sel
                views[i].setTextColor(Ui.TEXT)
                views[i].typeface = Type.bold(context)
                views[i].background = if (on) Ui.rounded(Fx.INFO_BG, 14, context, Fx.INDIGO).also { d -> d.setStroke(dp(2), Fx.INDIGO) } else Ui.rounded(Color.WHITE, 14, context, Fx.FIELD)
            }
        }
        options.forEach { (label, value) ->
            val t = TextView(context)
            t.text = label
            t.textSize = 15f
            t.gravity = Gravity.CENTER
            t.setPadding(dp(8), dp(10), dp(8), dp(10))
            t.setOnClickListener { paint(value); onPick(value) }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginEnd = dp(6)
            row.addView(t, lp)
            views += t
        }
        paint(selected)
        add(row, 6)
        return row
    }

    companion object {
        /** Makes a scrolling page and returns (the root view, the column to fill). */
        fun page(context: Context): Pair<ScrollView, Column> {
            val scroll = ScrollView(context)
            val inner = LinearLayout(context)
            inner.orientation = LinearLayout.VERTICAL
            val p = Ui.dp(context, 20)
            inner.setPadding(p, Ui.dp(context, 8), p, p * 2)
            scroll.addView(inner)
            return scroll to Column(context, inner)
        }
    }
}

/** One tab of the app. */
interface Screen {
    val view: View
    /** Called each time the tab is shown, and when the model state changes. */
    fun refresh() {}
}
