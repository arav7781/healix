package com.sahayak.health.ui

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.sahayak.health.app.AppPrefs
import com.sahayak.health.app.EngineHolder
import com.sahayak.health.app.HealthLog
import com.sahayak.health.app.LabStore
import com.sahayak.health.core.LabIntent
import com.sahayak.health.core.Lang
import com.sahayak.health.core.SymptomCheck
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Home, as in Arav's design: the header with the getting-ready bar, SOS and settings, a
 * greeting, the navy "How are you feeling today?" card that starts the symptom check, the
 * Ask bar, six quick checks with their last result, and today's medicine reminders.
 */
class HomeScreen(
    private val activity: Activity,
    private val actions: Actions,
) : Screen {
    interface Actions {
        fun symptomCheck(area: SymptomCheck.Area?)
        fun runCheck(kind: LabIntent.Kind)
        fun showTab(index: Int)
        fun settings()
        fun sos()
        fun speak()
    }

    override val view = FrameLayout(activity)
    private val scroll = ScrollView(activity)
    private val col = K.column(activity)
    private val status = TextView(activity)
    private val bar = K.Bar(activity, 0xFFDCE4EF.toInt(), Fx.INDIGO)
    private val grid = K.column(activity)
    private val todayBox = K.column(activity)
    private var built = false

    private fun dp(v: Int) = Ui.dp(activity, v)
    private val hindi get() = AppPrefs.hindiUi(activity)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)

    init {
        view.setBackgroundColor(Fx.CANVAS)
        col.setPadding(dp(20), dp(10), dp(20), dp(28))
        scroll.addView(col)
        scroll.isVerticalScrollBarEnabled = false
        scroll.clipToPadding = false
        view.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun build() {
        built = true
        col.removeAllViews()
        col.addView(header())
        crashCard()?.let { col.addView(it, K.lp(top = dp(12))) }

        // --- greeting -----------------------------------------------------------------------
        val day = SimpleDateFormat("EEEE, d MMMM", if (hindi) Locale("hi", "IN") else Locale("en", "IN")).format(Date())
        col.addView(K.text(activity, day, 14f, Fx.SUB, bold = true), K.lp(top = dp(18)))
        col.addView(K.heading(activity, greeting(), 28f), K.lp(top = dp(6)))

        // --- how are you feeling --------------------------------------------------------------
        col.addView(hero(), K.lp(top = dp(22)))

        // --- ask bar ----------------------------------------------------------------------------
        col.addView(askBar(), K.lp(h = dp(56), top = dp(22)))

        // --- quick checks -------------------------------------------------------------------------
        val head = K.row(activity, Gravity.BOTTOM)
        head.addView(K.heading(activity, t("Quick checks", "जल्दी जाँचें"), 18f), K.weight())
        head.addView(K.link(activity, t("See all", "सभी देखें")) { actions.showTab(1) })
        col.addView(head, K.lp(top = dp(18)))
        col.addView(grid, K.lp(top = dp(4)))

        // --- today ---------------------------------------------------------------------------------
        col.addView(K.heading(activity, t("Today", "आज"), 18f), K.lp(top = dp(24)))
        col.addView(todayBox, K.lp(top = dp(12)))

        val privacy = K.row(activity, Gravity.CENTER)
        privacy.addView(IconView(activity, Ic.LOCK, Fx.SUB), LinearLayout.LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(6) })
        privacy.addView(K.text(activity, t("Works offline. Your record stays on this phone.", "बिना इंटरनेट चलता है। आपका रिकॉर्ड इसी फ़ोन में रहता है।"), 12.5f, Fx.SUB))
        col.addView(privacy, K.lp(top = dp(22)))
    }

    /** Shown once after Healix closed by itself: copy the details to send to the developer. */
    private fun crashCard(): View? {
        val note = com.sahayak.health.app.CrashNote.last(activity) ?: return null
        val c = K.column(activity)
        c.background = Ui.rounded(Fx.WATCH_BG, 16, activity, Fx.AMBER_LINE)
        c.setPadding(dp(16), dp(14), dp(16), dp(14))
        c.addView(K.text(activity, t("Healix closed unexpectedly last time", "पिछली बार हीलिक्स अचानक बंद हो गई"), 15f, 0xFF3D2600.toInt(), bold = true))
        c.addView(K.text(activity, t("The details are saved only on this phone. You can copy them to send to the developer.",
            "जानकारी सिर्फ़ इसी फ़ोन में है। डेवलपर को भेजने के लिए कॉपी कर सकते हैं।"), 13.5f, 0xFF4A3412.toInt()), K.lp(top = dp(4)))
        val r = K.row(activity)
        r.addView(K.small(activity, t("Copy details", "कॉपी करें"), Ic.COPY) { Ui.copy(activity, "Healix crash", note) }, K.weight(h = dp(44)))
        r.addView(K.small(activity, t("Dismiss", "हटाएँ")) { com.sahayak.health.app.CrashNote.clear(activity); rebuild() }, K.weight(h = dp(44), start = dp(10)))
        c.addView(r, K.lp(top = dp(10)))
        return c
    }

    private fun header(): View {
        val top = K.row(activity)
        top.setPadding(0, dp(8), 0, dp(4))
        top.addView(K.logo(activity, 38))
        val names = K.column(activity)
        names.setPadding(dp(10), 0, dp(8), 0)
        names.addView(K.heading(activity, "Healix", 19f))
        val line = K.row(activity)
        // bar and status live for the whole screen; detach them from the old header on a rebuild.
        (bar.parent as? ViewGroup)?.removeView(bar)
        (status.parent as? ViewGroup)?.removeView(status)
        line.addView(bar, LinearLayout.LayoutParams(dp(44), dp(4)).apply { marginEnd = dp(8) })
        status.textSize = 12f
        status.setTextColor(Fx.SUB)
        status.typeface = Type.body(activity)
        status.maxLines = 1
        status.ellipsize = android.text.TextUtils.TruncateAt.END
        line.addView(status)
        names.addView(line, K.lp(top = dp(5)))
        top.addView(names, K.weight())
        top.addView(K.sos(activity, t("Emergency help", "इमरजेंसी मदद")) { actions.sos() })
        val gear = K.iconButton(activity, Ic.SLIDERS, t("Settings", "सेटिंग"), Fx.INK, Ui.rounded(Color.WHITE, 22, activity, Fx.GLASS_LINE)) { actions.settings() }
        (gear.layoutParams as LinearLayout.LayoutParams).marginStart = dp(10)
        top.addView(gear)
        return top
    }

    private fun hero(): View {
        val hero = K.column(activity)
        hero.background = Ui.rounded(Fx.NAVY, 24, activity)
        hero.setPadding(dp(22), dp(22), dp(22), dp(22))
        val r = K.row(activity, Gravity.TOP)
        val words = K.column(activity)
        words.addView(K.heading(activity, t("How are you feeling today?", "आज आप कैसा महसूस कर रहे हैं?"), 21f, Color.WHITE))
        words.addView(K.text(activity, t("Answer a few questions. You get clear next steps and a note for your doctor.",
            "कुछ सवालों के जवाब दें। आपको साफ़ अगले क़दम और डॉक्टर के लिए एक नोट मिलेगा।"), 14f, Fx.HERO_SUB), K.lp(top = dp(6)))
        r.addView(words, K.weight())
        val tile = K.tile(activity, Ic.STETHO, Fx.HERO_ICON, Fx.HERO_CHIP, 48, 26, 16)
        (tile.layoutParams as LinearLayout.LayoutParams).marginStart = dp(12)
        r.addView(tile)
        hero.addView(r)

        // Common complaints start the check with that area chosen.
        val chips = FlowRow(activity, dp(8))
        for ((area, label) in listOf(SymptomCheck.Area.FEVER to "Fever · बुखार", SymptomCheck.Area.HEADACHE to t("Headache", "सिरदर्द"),
            SymptomCheck.Area.COUGH_COLD to t("Cough", "खाँसी"), SymptomCheck.Area.STOMACH to t("Stomach pain", "पेट दर्द"))) {
            val c = K.chip(activity, label, Color.WHITE, Fx.HERO_CHIP)
            c.contentDescription = t("Check ", "जाँचें: ") + label
            Fx.pressable(c)
            c.setOnClickListener { actions.symptomCheck(area) }
            chips.addView(c)
        }
        hero.addView(chips, K.lp(top = dp(16)))
        val start = K.row(activity, Gravity.CENTER)
        start.background = Ui.rounded(Color.WHITE, 16, activity)
        start.addView(K.text(activity, t("Check a symptom", "लक्षण जाँचें"), 16f, Fx.NAVY, bold = true))
        start.addView(IconView(activity, Ic.ARROW, Fx.NAVY), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginStart = dp(8) })
        start.contentDescription = t("Check a symptom", "लक्षण जाँचें")
        Fx.pressable(start)
        start.setOnClickListener { actions.symptomCheck(null) }
        hero.addView(start, K.lp(h = dp(52), top = dp(16)))
        Fx.enter(hero, 40)
        return hero
    }

    private fun askBar(): View {
        val b = K.row(activity)
        b.background = Ui.rounded(Color.WHITE, 28, activity, Fx.GLASS_LINE)
        b.setPadding(dp(18), 0, dp(8), 0)
        b.addView(IconView(activity, Ic.CHAT, Fx.INDIGO), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })
        b.addView(K.text(activity, t("Ask Healix · हिंदी या English", "हीलिक्स से पूछें · हिंदी या English"), 15f, Fx.SUB), K.weight())
        val mic = K.iconButton(activity, Ic.MIC, t("Speak to Healix", "हीलिक्स से बोलें"), Color.WHITE, Ui.rounded(Fx.INDIGO, 20, activity), 40) { actions.speak() }
        b.addView(mic)
        b.contentDescription = t("Ask Healix", "हीलिक्स से पूछें")
        Fx.pressable(b)
        b.setOnClickListener { actions.showTab(2) }
        return b
    }

    private fun fillGrid() {
        grid.removeAllViews()
        val keys = listOf("pulse_finger", "walk_test", "balance", "steadiness", "tapping", "reaction")
        val all = LabStore.all(activity)
        var row: LinearLayout? = null
        keys.forEachIndexed { i, key ->
            val ch = Catalog.byKey(key) ?: return@forEachIndexed
            if (i % 2 == 0) { row = K.row(activity, Gravity.TOP); grid.addView(row, K.lp(top = if (i == 0) dp(8) else dp(12))) }
            val (fg, bg) = K.tint(key)
            val tile = K.column(activity)
            tile.background = K.card(activity, 20)
            tile.setPadding(dp(16), dp(16), dp(16), dp(16))
            tile.addView(K.tile(activity, iconFor(key, ch.icon), fg, bg))
            tile.addView(K.text(activity, shortName(key, ch), 15f, Fx.INK, bold = true), K.lp(top = dp(12)))
            val last = all.lastOrNull { it.kind == key }
            val sub = if (last == null) t("Not done yet", "अभी नहीं की") else pretty(key, last.text) + " · " + K.ago(last.at, hindi)
            tile.addView(K.text(activity, sub, 13f, Fx.SUB).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, K.lp(top = dp(2)))
            tile.contentDescription = shortName(key, ch) + ". " + sub
            Fx.pressable(tile)
            tile.setOnClickListener { actions.runCheck(ch.kind) }
            row!!.addView(tile, K.weight(start = if (i % 2 == 1) dp(12) else 0))
            Fx.enter(tile, 80L + 35L * i)
        }
    }

    private fun fillToday() {
        todayBox.removeAllViews()
        val meds = HealthLog.reminders(activity).groupBy { it.medicine.lowercase() }.values.map { it.last() }
        if (meds.isEmpty()) {
            val c = K.row(activity)
            c.background = K.card(activity, 20)
            c.setPadding(dp(16), dp(16), dp(16), dp(16))
            c.addView(K.tile(activity, Ic.PILL, Fx.INDIGO, Fx.INFO_BG, 44, 22, 14))
            val w = K.column(activity)
            w.setPadding(dp(14), 0, 0, 0)
            w.addView(K.text(activity, t("No medicine reminders yet", "अभी कोई दवा रिमाइंडर नहीं"), 15f, Fx.INK, bold = true))
            w.addView(K.text(activity, t("Ask Healix: \"Remind me to take my BP medicine at 9 PM\"", "हीलिक्स से कहें: \"रात 9 बजे बीपी की दवा याद दिलाना\""), 13f, Fx.SUB), K.lp(top = dp(2)))
            c.addView(w, K.weight())
            Fx.pressable(c)
            c.setOnClickListener { actions.showTab(2) }
            todayBox.addView(c)
            return
        }
        val startOfDay = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
        meds.forEachIndexed { i, m ->
            val c = K.row(activity)
            c.background = K.card(activity, 20)
            c.setPadding(dp(16), dp(16), dp(16), dp(16))
            c.addView(K.tile(activity, Ic.PILL, Fx.INDIGO, Fx.INFO_BG, 44, 22, 14))
            val w = K.column(activity)
            w.setPadding(dp(14), 0, dp(10), 0)
            w.addView(K.text(activity, m.medicine.replaceFirstChar { it.uppercase() } + " · " + m.time, 15f, Fx.INK, bold = true))
            w.addView(K.text(activity, if (m.daily) t("Every day", "रोज़") else t("Once", "एक बार"), 13f, Fx.SUB), K.lp(top = dp(2)))
            c.addView(w, K.weight())
            val takenToday = HealthLog.taken(activity, m.medicine).any { it >= startOfDay }
            val btn = K.text(activity, if (takenToday) t("Taken", "ले ली") else t("Mark taken", "ले ली"), 14f, if (takenToday) Fx.GOOD else 0xFF0E55B0.toInt(), bold = true)
            btn.gravity = Gravity.CENTER
            btn.setPadding(dp(14), 0, dp(14), 0)
            btn.background = if (takenToday) Ui.rounded(Fx.GOOD_BG, 12, activity) else Ui.rounded(0xFFF2F8FF.toInt(), 12, activity, 0xFFCFE0F5.toInt())
            if (!takenToday) {
                Fx.pressable(btn)
                btn.setOnClickListener { HealthLog.addTaken(activity, m.medicine); fillToday() }
            }
            btn.contentDescription = if (takenToday) t("Taken today", "आज ले ली") else t("Mark ${m.medicine} as taken", "${m.medicine} ली गई")
            c.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)))
            todayBox.addView(c, K.lp(top = if (i == 0) 0 else dp(10)))
        }
    }

    private fun iconFor(key: String, fallback: Ic) = when (key) {
        "pulse_finger" -> Ic.HEART_PULSE
        else -> fallback
    }

    private fun shortName(key: String, ch: CheckInfo): String = when (key) {
        "pulse_finger" -> t("Heart rate", "धड़कन")
        "walk_test" -> t("Walk test", "चलने की जाँच")
        "balance" -> t("Balance", "संतुलन")
        "steadiness" -> t("Hand steadiness", "हाथ की स्थिरता")
        "tapping" -> t("Finger tapping", "उँगली की रफ़्तार")
        "reaction" -> t("Reaction time", "प्रतिक्रिया समय")
        else -> t(ch.en, ch.hi)
    }

    /** Results are saved like "72 bpm" or "1.2 sway"; show them the way the design does. */
    private fun pretty(key: String, text: String): String = when (key) {
        "balance" -> t("done", "हो गई")
        "steadiness" -> t("done", "हो गई")
        else -> text
    }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 4..11 -> t("Good morning.", "सुप्रभात।")
            in 12..16 -> t("Good afternoon.", "नमस्ते।")
            in 17..21 -> t("Good evening.", "शुभ संध्या।")
            else -> t("Namaste.", "नमस्ते।")
        }
    }

    override fun refresh() {
        if (!built) build()
        val pct = EngineHolder.loadPercent
        if (pct >= 0) {
            bar.visibility = View.VISIBLE
            bar.fraction = pct / 100f
            status.text = t("Getting ready · $pct%", "तैयार हो रही है · $pct%")
        } else {
            bar.visibility = View.GONE
            status.text = if (EngineHolder.engine != null) t("Ready · works offline", "तैयार · बिना इंटरनेट")
            else t("Checks ready · assistant needs a model", "जाँचें तैयार · सहायक को मॉडल चाहिए")
        }
        fillGrid()
        fillToday()
    }

    /** Rebuild everything (after the language changes). */
    fun rebuild() { built = false; refresh() }
}

/** Lays children left to right and wraps to a new line, like CSS flex-wrap. */
class FlowRow(context: android.content.Context, private val gap: Int) : ViewGroup(context) {
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = MeasureSpec.getSize(wSpec) - paddingLeft - paddingRight
        var x = 0; var y = 0; var lineH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            c.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += lineH + gap; lineH = 0 }
            x += c.measuredWidth + gap
            lineH = maxOf(lineH, c.measuredHeight)
        }
        setMeasuredDimension(MeasureSpec.getSize(wSpec), y + lineH + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l - paddingLeft - paddingRight
        var x = 0; var y = 0; var lineH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += lineH + gap; lineH = 0 }
            c.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + c.measuredWidth, paddingTop + y + c.measuredHeight)
            x += c.measuredWidth + gap
            lineH = maxOf(lineH, c.measuredHeight)
        }
    }
}
