package com.sahayak.health.ui

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.sahayak.health.app.AppPrefs
import com.sahayak.health.app.FitnessStore
import com.sahayak.health.app.HealthLog
import com.sahayak.health.app.LabStore
import com.sahayak.health.core.Lang
import com.sahayak.health.core.SymptomCheck
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * My record, as in Arav's design: copy a summary for the doctor, every check with its last
 * value, the change from last time and a small trend line, symptom checks, medicine
 * reminders with the last seven days, and steps this week. Kept only on this phone.
 */
class TrackScreen(private val activity: Activity, private val runCheck: (com.sahayak.health.core.LabIntent.Kind) -> Unit) : Screen {
    override val view = FrameLayout(activity)
    private val col = K.column(activity)

    private fun dp(v: Int) = Ui.dp(activity, v)
    private val hindi get() = AppPrefs.hindiUi(activity)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)
    private val fmt = SimpleDateFormat("d MMM, h:mm a", Locale("en", "IN"))

    init {
        view.setBackgroundColor(Fx.CANVAS)
        val scroll = ScrollView(activity)
        col.setPadding(dp(20), dp(22), dp(20), dp(28))
        scroll.addView(col)
        scroll.isVerticalScrollBarEnabled = false
        view.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    override fun refresh() {
        col.removeAllViews()
        col.addView(K.heading(activity, t("My record", "मेरा रिकॉर्ड"), 28f))
        col.addView(K.text(activity, t("Your checks, symptoms and medicines. Saved only on this phone.", "आपकी जाँचें, लक्षण और दवाएँ। सिर्फ़ इसी फ़ोन में सेव।"), 15f, Fx.SUB), K.lp(top = dp(6)))
        val copy = K.primary(activity, t("Copy a summary for my doctor", "डॉक्टर के लिए सारांश कॉपी करें"), Ic.COPY, 60) { Ui.copy(activity, "Healix summary", summary()) }
        copy.background = Ui.rounded(Fx.NAVY, 18, activity)
        col.addView(copy, K.lp(h = dp(60), top = dp(20)))

        checks()
        symptoms()
        medicines()
        activityWeek()
        for (i in 2 until col.childCount) Fx.enter(col.getChildAt(i), 30L * minOf(i, 12))
    }

    private fun section(title: String, right: String? = null) {
        val r = K.row(activity, Gravity.BOTTOM)
        r.addView(K.heading(activity, title, 18f), K.weight())
        if (right != null) r.addView(K.text(activity, right, 13f, Fx.SUB))
        col.addView(r, K.lp(top = dp(22)))
    }

    private fun listCard(): LinearLayout {
        val c = K.column(activity)
        c.background = K.card(activity, 20)
        c.setPadding(dp(16), dp(4), dp(16), dp(4))
        col.addView(c, K.lp(top = dp(10)))
        return c
    }

    private fun divider(c: LinearLayout) = c.addView(View(activity).apply { setBackgroundColor(Fx.LINE) }, K.lp(h = maxOf(1, dp(1))))

    // --- checks ---------------------------------------------------------------------------

    private fun checks() {
        section(t("Checks", "जाँचें"))
        val all = LabStore.all(activity)
        val shown = Catalog.checks.filter { ch -> all.any { it.kind == ch.key } }
        if (shown.isEmpty()) { empty(t("No checks yet. Open the Checks tab to start one.", "अभी कोई जाँच नहीं। जाँच शुरू करने के लिए जाँच टैब खोलें।")); return }
        val card = listCard()
        shown.forEachIndexed { i, ch ->
            if (i > 0) divider(card)
            val list = all.filter { it.kind == ch.key }
            val last = list.last()
            val row = K.row(activity)
            row.setPadding(0, dp(14), 0, dp(14))
            val w = K.column(activity)
            val label = t(ch.en, ch.hi) + if (ch.key == "walk_test") t(" · under 12 s is good", " · 12 सेकंड से कम अच्छा") else ""
            w.addView(K.text(activity, label, 13f, Fx.SUB, bold = true))
            val (num, unit) = split(last.text)
            val v = K.heading(activity, num, 20f)
            val line = K.row(activity, Gravity.BOTTOM)
            line.addView(v)
            if (unit.isNotEmpty()) line.addView(K.text(activity, " $unit", 13f, Fx.SUB, bold = true))
            w.addView(line, K.lp(top = dp(3)))
            val prev = if (list.size >= 2) list[list.size - 2].value else null
            val (change, color) = change(ch, last.value, prev)
            w.addView(K.text(activity, change, 13f, color, bold = true), K.lp(top = dp(3)))
            row.addView(w, K.weight())
            if (list.size >= 2) {
                val sp = Spark(activity)
                sp.values = list.takeLast(6).map { it.value }
                sp.contentDescription = t("Trend of your last readings", "पिछली रीडिंग का रुझान")
                row.addView(sp, LinearLayout.LayoutParams(dp(104), dp(40)))
            } else {
                val one = K.text(activity, t("1 reading", "1 रीडिंग"), 12f, Fx.SUB)
                one.gravity = Gravity.CENTER
                one.background = DashedBox(activity)
                row.addView(one, LinearLayout.LayoutParams(dp(104), dp(40)))
            }
            row.contentDescription = label + ". " + last.text + ". " + change
            row.setOnClickListener { runCheck(ch.kind) }
            card.addView(row)
        }
    }

    /** "72 bpm" -> ("72", "bpm"). */
    private fun split(text: String): Pair<String, String> {
        val i = text.indexOf(' ')
        return if (i > 0) text.substring(0, i) to text.substring(i + 1) else text to ""
    }

    private fun change(ch: CheckInfo, now: Double, before: Double?): Pair<String, Int> {
        if (before == null) return t("Trend shows after 2 readings", "2 रीडिंग के बाद रुझान दिखेगा") to Fx.SUB
        val d = now - before
        val small = Math.abs(d) < maxOf(0.05 * Math.abs(before), 0.05)
        if (small) return t("Same as last time", "पिछली बार जैसा") to Fx.SUB
        val amount = if (Math.abs(d) >= 10) Math.round(Math.abs(d)).toString() else String.format(Locale.US, "%.1f", Math.abs(d))
        val timed = ch.key == "walk_test" || ch.key == "sit_to_stand" || ch.key == "reaction"
        val unit = when (ch.key) { "walk_test", "sit_to_stand" -> " s"; "reaction" -> " ms"; else -> "" }
        val better = when {
            ch.band != null -> now >= ch.band.first && now <= ch.band.second
            ch.lowerIsBetter -> d < 0
            else -> d > 0
        }
        val color = if (better) Fx.GOOD else Fx.WATCH
        val text = if (timed) {
            if (d < 0) t("$amount$unit faster than last time", "पिछली बार से $amount$unit तेज़") else t("$amount$unit slower than last time", "पिछली बार से $amount$unit धीमा")
        } else (if (d < 0) "↓ " else "↑ ") + amount + t(" from last time", " पिछली बार से")
        return text to color
    }

    // --- symptom checks ---------------------------------------------------------------------

    private fun symptoms() {
        section(t("Symptom checks", "लक्षण जाँचें"))
        val sym = HealthLog.symptoms(activity).takeLast(10).reversed()
        if (sym.isEmpty()) { empty(t("None yet. Start one from Home: \"How are you feeling today?\"", "अभी कोई नहीं। होम से शुरू करें: \"आज आप कैसा महसूस कर रहे हैं?\"")); return }
        val card = listCard()
        var first = true
        for (s in sym) {
            val area = SymptomCheck.Area.values().firstOrNull { it.name == s.area } ?: continue
            val level = SymptomCheck.Level.values().firstOrNull { it.name == s.level } ?: continue
            if (!first) divider(card)
            first = false
            val wrap = K.column(activity)
            val row = K.row(activity)
            row.setPadding(0, dp(14), 0, dp(14))
            row.addView(K.Shape(activity, level), LinearLayout.LayoutParams(dp(22), dp(20)))
            val w = K.column(activity)
            w.addView(K.text(activity, SymptomCheck.areaName(area, hindi), 15f, Fx.INK, bold = true))
            w.addView(K.text(activity, K.ago(s.at, hindi).replaceFirstChar { it.uppercase() } + " · " + K.look(level, hindi).label, 13f, Fx.SUB), K.lp(top = dp(2)))
            row.addView(w, K.weight(start = dp(12)))
            val chev = IconView(activity, Ic.CHEVRON, 0xFF9AA8BA.toInt())
            row.addView(chev, LinearLayout.LayoutParams(dp(18), dp(18)))
            wrap.addView(row)
            val note = K.text(activity, s.note, 14f, Fx.SUB2)
            note.background = Ui.rounded(Fx.CANVAS, 12, activity)
            note.setPadding(dp(14), dp(12), dp(14), dp(12))
            note.setTextIsSelectable(true)
            note.visibility = View.GONE
            wrap.addView(note, K.lp().apply { bottomMargin = dp(14) })
            row.contentDescription = SymptomCheck.areaName(area, hindi) + ". " + K.look(level, hindi).label
            row.setOnClickListener {
                val open = note.visibility == View.GONE
                note.visibility = if (open) View.VISIBLE else View.GONE
                chev.rotation = if (open) 90f else 0f
            }
            card.addView(wrap)
        }
    }

    // --- medicines ------------------------------------------------------------------------------

    private fun medicines() {
        section(t("Medicine reminders", "दवा रिमाइंडर"))
        val meds = HealthLog.reminders(activity).groupBy { it.medicine.lowercase() }.values.map { it.last() }
        if (meds.isEmpty()) { empty(t("None yet. In Ask, say \"remind me to take my BP medicine at 9 PM\".", "अभी कोई नहीं। पूछें में कहें \"रात 9 बजे बीपी की दवा याद दिलाना\"।")); return }
        val day = 86_400_000L
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val today = cal.timeInMillis
        val names = SimpleDateFormat("EEE", if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
        for (m in meds) {
            val c = K.column(activity)
            c.background = K.card(activity, 20)
            c.setPadding(dp(16), dp(16), dp(16), dp(16))
            val head = K.row(activity)
            head.addView(K.tile(activity, Ic.PILL, Fx.INDIGO, Fx.INFO_BG))
            val w = K.column(activity)
            w.addView(K.text(activity, m.medicine.replaceFirstChar { it.uppercase() } + " · " + m.time, 15f, Fx.INK, bold = true))
            val taken = HealthLog.taken(activity, m.medicine)
            val days = (6 downTo 0).map { k -> today - k * day }
            val since = m.at - (m.at % day) - day
            val counted = days.filter { it >= since }
            val hit = counted.count { d -> taken.any { it >= d && it < d + day } }
            w.addView(K.text(activity, t("Taken $hit of the last ${counted.size} days", "पिछले ${counted.size} में से $hit दिन ली"), 13f, Fx.SUB), K.lp(top = dp(2)))
            head.addView(w, K.weight(start = dp(12)))
            c.addView(head)
            val grid = K.row(activity)
            days.forEachIndexed { i, d ->
                val cell = K.column(activity)
                cell.setGravity(Gravity.CENTER_HORIZONTAL)
                val did = taken.any { it >= d && it < d + day }
                val before = d < since
                val mark: View = when {
                    did -> Icons.box(activity, Ic.CHECK, Color.WHITE, 14, 28, Ui.rounded(Fx.TEAL, 14, activity))
                    before -> View(activity).apply { background = Ui.rounded(Fx.CANVAS, 14, activity) }
                    i == 6 -> View(activity).apply { background = Ui.rounded(Color.WHITE, 14, activity, Fx.DOT) }
                    else -> K.text(activity, "–", 13f, Fx.WATCH, bold = true).apply { gravity = Gravity.CENTER; background = DashedCircle(activity) }
                }
                cell.addView(mark, LinearLayout.LayoutParams(dp(28), dp(28)))
                cell.addView(K.text(activity, if (i == 6) t("Today", "आज") else names.format(Date(d)), 11f, if (i == 6) Fx.INK else Fx.SUB, bold = true).apply { gravity = Gravity.CENTER }, K.lp(top = dp(4)))
                grid.addView(cell, K.weight(start = if (i > 0) dp(6) else 0))
            }
            c.addView(grid, K.lp(top = dp(14)))
            col.addView(c, K.lp(top = dp(10)))
        }
    }

    // --- activity -------------------------------------------------------------------------------

    private fun activityWeek() {
        val week = FitnessStore.week(activity)
        val known = week.filterNotNull()
        section(t("Activity this week", "इस हफ़्ते की गतिविधि"),
            if (known.isEmpty()) null else t("avg ${String.format(Locale("en", "IN"), "%,d", known.sum() / known.size)} steps a day", "औसत ${known.sum() / known.size} क़दम रोज़"))
        val c = K.column(activity)
        c.background = K.card(activity, 20)
        c.setPadding(dp(16), dp(16), dp(16), dp(12))
        if (known.isEmpty()) {
            c.addView(K.text(activity, t("Steps show here once Healix can read your step counter. Allow \"Physical activity\" when Healix asks.",
                "जब हीलिक्स आपका स्टेप काउंटर पढ़ सकेगी, क़दम यहाँ दिखेंगे। हीलिक्स पूछे तो \"शारीरिक गतिविधि\" की अनुमति दें।"), 14f, Fx.SUB))
            col.addView(c, K.lp(top = dp(10)))
            return
        }
        val bars = Bars(activity)
        bars.values = week.map { it ?: 0 }
        c.addView(bars, K.lp(h = dp(110)))
        val labels = K.row(activity)
        val day = 86_400_000L
        val names = SimpleDateFormat("EEE", if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
        for (k in 6 downTo 0) {
            val l = K.text(activity, if (k == 0) t("Today", "आज") else names.format(Date(System.currentTimeMillis() - k * day)), 11f, if (k == 0) Fx.INK else Fx.SUB, bold = true)
            l.gravity = Gravity.CENTER
            labels.addView(l, K.weight())
        }
        c.addView(labels, K.lp(top = dp(8)))
        col.addView(c, K.lp(top = dp(10)))
    }

    private fun empty(s: String) {
        val v = K.text(activity, s, 14f, Fx.SUB)
        v.background = K.card(activity, 20)
        v.setPadding(dp(16), dp(14), dp(16), dp(14))
        col.addView(v, K.lp(top = dp(10)))
    }

    /** Plain text for a doctor: latest readings, recent symptom checks, reminders. */
    private fun summary(): String {
        val sb = StringBuilder("Healix health summary (phone wellness checks, not medical tests)\n")
        val all = LabStore.all(activity)
        for (ch in Catalog.checks) {
            val list = all.filter { it.kind == ch.key }.takeLast(3)
            if (list.isEmpty()) continue
            sb.append("\n").append(ch.en).append(": ").append(list.joinToString("; ") { it.text + " (" + fmt.format(Date(it.at)) + ")" })
        }
        val sym = HealthLog.symptoms(activity).takeLast(3)
        if (sym.isNotEmpty()) sb.append("\n\nSymptom checks:\n").append(sym.joinToString("\n") { "- " + fmt.format(Date(it.at)) + ": " + it.note })
        val meds = HealthLog.reminders(activity).map { "${it.medicine} at ${it.time}" }.distinct()
        if (meds.isNotEmpty()) sb.append("\n\nMedicine reminders: ").append(meds.joinToString(", "))
        return sb.toString()
    }
}

/** A small trend line with a dot on the newest reading. */
class Spark(context: Context) : View(context) {
    var values: List<Double> = emptyList()
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d; color = Fx.INDIGO; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Fx.INDIGO }
    override fun onDraw(c: Canvas) {
        if (values.size < 2) return
        val lo = values.minOrNull()!!; val hi = values.maxOrNull()!!
        val pad = 5 * d
        val w = width - 2 * pad; val h = height - 2 * pad
        fun x(i: Int) = pad + w * i / (values.size - 1)
        fun y(v: Double) = if (hi == lo) height / 2f else (pad + h * (1 - (v - lo) / (hi - lo))).toFloat()
        val p = Path()
        values.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v)) else p.lineTo(x(i), y(v)) }
        c.drawPath(p, line)
        c.drawCircle(x(values.size - 1), y(values.last()), 4 * d, dot)
    }
}

/** Seven soft bars; today's is the strong blue. */
class Bars(context: Context) : View(context) {
    var values: List<Int> = emptyList()
    private val d = resources.displayMetrics.density
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB9D6F7.toInt() }
    private val strong = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Fx.INDIGO }
    override fun onDraw(c: Canvas) {
        if (values.isEmpty()) return
        val max = maxOf(1, values.maxOrNull() ?: 1)
        val gap = 10 * d
        val bw = (width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, v ->
            val h = maxOf(4 * d, height * v.toFloat() / max)
            val l = i * (bw + gap)
            c.drawRoundRect(android.graphics.RectF(l, height - h, l + bw, height.toFloat()), 6 * d, 6 * d, if (i == values.size - 1) strong else soft)
        }
    }
}

/** A dashed rounded box ("1 reading"). */
class DashedBox(context: Context) : android.graphics.drawable.Drawable() {
    private val d = context.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d; color = Fx.DOT; pathEffect = DashPathEffect(floatArrayOf(4 * d, 3 * d), 0f) }
    override fun draw(c: Canvas) { val b = bounds; c.drawRoundRect(android.graphics.RectF(b.left + d, b.top + d, b.right - d, b.bottom - d), 10 * d, 10 * d, p) }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Drawable API") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** A dashed amber circle: a day the medicine wasn't marked taken. */
class DashedCircle(context: Context) : android.graphics.drawable.Drawable() {
    private val d = context.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; color = 0xFFD19A4A.toInt(); pathEffect = DashPathEffect(floatArrayOf(3 * d, 3 * d), 0f) }
    override fun draw(c: Canvas) { val b = bounds; c.drawCircle(b.exactCenterX(), b.exactCenterY(), minOf(b.width(), b.height()) / 2f - d, p) }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Drawable API") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
