package com.sahayak.health.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.sahayak.health.app.AppPrefs
import com.sahayak.health.app.HealthLog
import com.sahayak.health.core.Lang
import com.sahayak.health.core.SymptomCheck
import com.sahayak.health.core.SymptomCheck.AgeGroup
import com.sahayak.health.core.SymptomCheck.Area
import com.sahayak.health.core.SymptomCheck.Condition
import com.sahayak.health.core.SymptomCheck.Duration
import com.sahayak.health.core.SymptomCheck.Level
import com.sahayak.health.core.SymptomCheck.Severity

/**
 * The symptom check agent, as one card in the conversation: one question at a time, big
 * answer buttons, then how urgent it is, what to do, what to watch for and a note for the
 * doctor. The rules are in core/SymptomCheck; this is only the screen.
 */
class SymptomFlow(
    private val activity: Activity,
    private val hindi: Boolean,
    startArea: Area?,
    private val said: String,
    prefillDuration: Duration?,
    private val events: Events,
) {
    interface Events {
        fun changed() {}
        fun finished(level: Level, title: String, say: String) {}
        fun ask(question: String) {}
        fun call(number: String) {}
    }

    val view = LinearLayout(activity)
    private val body = LinearLayout(activity)
    private val progress = View(activity)
    private val progressBg = LinearLayout(activity)

    private var area: Area? = startArea
    private var age: AgeGroup? = null
    private var duration: Duration? = prefillDuration
    private var severity: Severity? = null
    private val flagsYes = LinkedHashSet<String>()
    private val conditions = LinkedHashSet<Condition>()
    private var flagIndex = 0
    private val history = ArrayList<() -> Unit>()

    private fun dp(v: Int) = Ui.dp(activity, v)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)

    init {
        view.orientation = LinearLayout.VERTICAL
        view.background = W.card(activity, 24)
        view.elevation = dp(3).toFloat()
        view.setPadding(dp(18), dp(16), dp(18), dp(16))
        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.CENTER_VERTICAL)
        head.addView(Icons.box(activity, Ic.CROSS, Color.WHITE, 18, 36, W.brand(activity, 18)), LinearLayout.LayoutParams(dp(36), dp(36)))
        val title = W.text(activity, t("Symptom check", "लक्षण जाँच"), 16f, Fx.INK, medium = true)
        title.setPadding(dp(12), 0, 0, 0)
        head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        view.addView(head)
        progressBg.background = Ui.rounded(0xFFE6EEF6.toInt(), 3, activity)
        progress.background = Ui.rounded(Fx.TEAL, 3, activity)
        progressBg.addView(progress, LinearLayout.LayoutParams(0, dp(5)))
        view.addView(progressBg, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(5), dp(12)))
        body.orientation = LinearLayout.VERTICAL
        view.addView(body, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(6)))
        next()
    }

    // --- steps -----------------------------------------------------------------------

    private fun setProgress(f: Float) {
        progressBg.post {
            val w = (progressBg.width * f.coerceIn(0.05f, 1f)).toInt()
            progress.layoutParams = LinearLayout.LayoutParams(w, dp(5))
        }
    }

    private fun next() {
        when {
            area == null -> askArea()
            age == null -> askWho()
            flagIndex < SymptomCheck.flags(area!!).size -> askFlag()
            duration == null -> askDuration()
            severity == null -> askSeverity()
            else -> askConditions()
        }
    }

    private fun step(question: String, sub: String?, fraction: Float, build: (LinearLayout) -> Unit) {
        setProgress(fraction)
        body.removeAllViews()
        val q = W.text(activity, question, 19f, Fx.INK, medium = true)
        q.setPadding(0, dp(8), 0, 0)
        body.addView(q)
        if (sub != null) { val s = W.text(activity, sub, 14f, Fx.SUB); s.setPadding(0, dp(4), 0, 0); body.addView(s) }
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        build(box)
        body.addView(box, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(10)))
        if (history.isNotEmpty()) {
            val back = W.text(activity, t("Back", "पीछे"), 15f, Fx.SUB)
            back.setPadding(0, dp(10), dp(16), dp(2))
            back.setOnClickListener { val undo = history.removeAt(history.size - 1); undo(); next() }
            body.addView(back)
        }
        body.alpha = 0f; body.translationX = dp(24).toFloat()
        body.animate().alpha(1f).translationX(0f).setInterpolator(Fx.spring(0.8f)).setDuration(360).start()
        events.changed()
    }

    private fun option(box: LinearLayout, label: String, primary: Boolean = false, onClick: () -> Unit) {
        val b = TextView(activity)
        b.text = label
        b.textSize = 16f
        b.setTextColor(if (primary) Color.WHITE else Fx.INK)
        b.gravity = Gravity.CENTER_VERTICAL
        b.minHeight = dp(52)
        b.setPadding(dp(16), dp(12), dp(16), dp(12))
        b.background = if (primary) Ui.rounded(Fx.INDIGO, 16, activity) else Ui.rounded(0xFFF2F6FA.toInt(), 16, activity, 0xFFDCE6F0.toInt())
        Fx.pressable(b)
        b.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        box.addView(b, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(8)))
    }

    private fun askArea() = step(t("What's bothering you most?", "सबसे ज़्यादा क्या तकलीफ़ है?"), null, 0.08f) { box ->
        for (a in Area.values()) option(box, SymptomCheck.areaName(a, hindi)) {
            area = a; flagIndex = 0
            history += { area = null }
            next()
        }
    }

    private fun askWho() {
        val saved = AppPrefs.ageGroup(activity).let { s -> AgeGroup.values().firstOrNull { it.name == s } }
        step(t("Who is this for?", "यह किसके लिए है?"), t("Age changes what's urgent.", "उम्र से तय होता है कि क्या ज़रूरी है।"), 0.18f) { box ->
            if (saved != null) option(box, t("Me (${ageName(saved)})", "मैं (${ageName(saved)})"), primary = true) { pickAge(saved, remember = false) }
            for (g in AgeGroup.values()) option(box, ageName(g)) { pickAge(g, remember = saved == null) }
        }
    }

    private fun pickAge(g: AgeGroup, remember: Boolean) {
        age = g
        if (remember && (g == AgeGroup.ADULT || g == AgeGroup.OLDER)) AppPrefs.setAgeGroup(activity, g.name)
        history += { age = null }
        next()
    }

    private fun ageName(g: AgeGroup) = when (g) {
        AgeGroup.UNDER_5 -> t("A child under 5", "5 साल से छोटा बच्चा")
        AgeGroup.CHILD -> t("A child 5 to 17", "5 से 17 साल का बच्चा")
        AgeGroup.ADULT -> t("Adult, 18 to 59", "बड़े, 18 से 59 साल")
        AgeGroup.OLDER -> t("60 or older", "60 या ज़्यादा उम्र")
    }

    private fun askFlag() {
        val list = SymptomCheck.flags(area!!)
        val fl = list[flagIndex]
        val frac = 0.25f + 0.4f * flagIndex / list.size
        step(fl.text(hindi), if (flagIndex == 0) t("A few quick yes or no questions about warning signs.", "चेतावनी के लक्षणों के बारे में कुछ हाँ/ना सवाल।") else null, frac) { box ->
            val row = LinearLayout(activity)
            row.orientation = LinearLayout.HORIZONTAL
            fun yn(label: String, yes: Boolean) {
                val b = TextView(activity)
                b.text = label
                b.textSize = 17f
                b.gravity = Gravity.CENTER
                b.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                b.setTextColor(if (yes) Fx.URGENT else Fx.INK)
                b.background = Ui.rounded(if (yes) Fx.URGENT_BG else 0xFFF2F6FA.toInt(), 16, activity, if (yes) 0x33C0262D else 0xFFDCE6F0.toInt())
                Fx.pressable(b)
                b.setOnClickListener {
                    val idx = flagIndex
                    if (yes) flagsYes += fl.id
                    flagIndex++
                    history += { flagIndex = idx; flagsYes -= fl.id }
                    if (yes && fl.level == Level.EMERGENCY) finish() else next()
                }
                row.addView(b, LinearLayout.LayoutParams(0, dp(56), 1f).apply { if (!yes) marginStart = dp(10) })
            }
            yn(t("Yes", "हाँ"), true)
            yn(t("No", "नहीं"), false)
            box.addView(row)
        }
    }

    private fun askDuration() = step(t("How long has this been going on?", "यह कब से है?"), null, 0.72f) { box ->
        for ((d, label) in listOf(Duration.TODAY to t("Started today", "आज से"), Duration.DAYS_1_3 to t("1 to 3 days", "1 से 3 दिन"),
            Duration.DAYS_4_7 to t("4 to 7 days", "4 से 7 दिन"), Duration.OVER_WEEK to t("More than a week", "एक हफ़्ते से ज़्यादा"))) {
            option(box, label) { duration = d; history += { duration = null }; next() }
        }
    }

    private fun askSeverity() = step(t("How bad is it?", "तकलीफ़ कितनी है?"), null, 0.82f) { box ->
        for ((s, label) in listOf(Severity.MILD to t("Mild: I can do my usual things", "हल्की: रोज़ के काम कर पा रहे हैं"),
            Severity.MODERATE to t("Moderate: it gets in the way", "मध्यम: काम में रुकावट आती है"),
            Severity.SEVERE to t("Severe: I can hardly do anything", "बहुत ज़्यादा: कुछ कर नहीं पा रहे"))) {
            option(box, label) { severity = s; history += { severity = null }; next() }
        }
    }

    private fun askConditions() = step(t("Any of these apply?", "क्या इनमें से कुछ लागू है?"), t("Tap all that apply, then Done.", "जो लागू हों सब चुनें, फिर हो गया दबाएँ।"), 0.92f) { box ->
        val opts = listOf(Condition.PREGNANT to t("Pregnant", "गर्भवती"), Condition.DIABETES to t("Diabetes", "डायबिटीज़"),
            Condition.HEART to t("Heart disease", "दिल की बीमारी"), Condition.BP to t("High BP", "हाई बीपी"),
            Condition.LUNG to t("Asthma or lung disease", "दमा या फेफड़े की बीमारी"))
        for ((c, label) in opts) {
            val b = TextView(activity)
            fun paint() {
                val on = c in conditions
                b.text = label
                b.setTextColor(if (on) Fx.INDIGO else Fx.INK)
                b.background = Ui.rounded(if (on) Fx.INFO_BG else 0xFFF2F6FA.toInt(), 16, activity, if (on) Fx.INDIGO else 0xFFDCE6F0.toInt())
            }
            b.textSize = 16f
            b.minHeight = dp(50)
            b.gravity = Gravity.CENTER_VERTICAL
            b.setPadding(dp(16), dp(10), dp(16), dp(10))
            paint()
            b.setOnClickListener { if (c in conditions) conditions -= c else conditions += c; paint() }
            box.addView(b, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(8)))
        }
        option(box, t("Done", "हो गया"), primary = true) { history += { }; finish() }
    }

    // --- the result --------------------------------------------------------------------

    private fun finish() {
        val a = SymptomCheck.Answers(area ?: Area.OTHER, age ?: AgeGroup.ADULT, duration ?: Duration.TODAY,
            severity ?: Severity.MODERATE, flagsYes.toSet(), if (conditions.isEmpty()) setOf(Condition.NONE) else conditions.toSet(), said)
        val r = SymptomCheck.assess(a, hindi)
        HealthLog.addSymptom(activity, a.area.name, r.level.name, r.doctorNote)
        setProgress(1f)
        body.removeAllViews()
        val title = SymptomCheck.levelTitle(r.level, hindi)

        val banner = LinearLayout(activity)
        banner.orientation = LinearLayout.VERTICAL
        val (bg, fg, shape) = when (r.level) {
            Level.EMERGENCY -> Triple(Fx.URGENT, Color.WHITE, "■")
            Level.DOCTOR_TODAY -> Triple(Fx.URGENT_BG, Fx.URGENT, "■")
            Level.DOCTOR_SOON -> Triple(Fx.WATCH_BG, Fx.WATCH, "▲")
            Level.SELF_CARE -> Triple(Fx.GOOD_BG, Fx.GOOD, "●")
        }
        banner.background = Ui.rounded(bg, 18, activity)
        banner.setPadding(dp(16), dp(14), dp(16), dp(14))
        val bh = LinearLayout(activity)
        bh.orientation = LinearLayout.HORIZONTAL
        bh.setGravity(Gravity.CENTER_VERTICAL)
        bh.addView(IconView(activity, if (r.level == Level.SELF_CARE) Ic.CHECK else Ic.ALERT, fg), LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(10) })
        bh.addView(W.text(activity, title, 20f, fg, medium = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        banner.addView(bh)
        for (b in r.because) banner.addView(W.text(activity, b, 14f, fg).apply { setPadding(0, dp(4), 0, 0); alpha = 0.92f })
        body.addView(banner, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(10)))
        if (r.level == Level.EMERGENCY) {
            val call = W.pill(activity, t("Call 112 now", "अभी 112 पर फ़ोन करें"), true) { events.call("112") }
            call.background = Ui.rounded(Fx.URGENT, 26, activity)
            body.addView(call, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(10)))
        }

        fun list(head: String, items: List<String>, mark: String) {
            body.addView(W.text(activity, head, 16f, Fx.INK, medium = true).apply { setPadding(0, dp(16), 0, dp(2)) })
            for (i in items) body.addView(W.text(activity, "$mark  $i", 15f, Fx.INK).apply { setPadding(0, dp(4), 0, 0) })
        }
        list(t("What to do", "क्या करें"), r.care, "•")
        list(t("Get help at once if this becomes yes", "इनमें से कुछ भी हो तो तुरंत मदद लें"), r.watchFor, "–")

        val noteBox = LinearLayout(activity)
        noteBox.orientation = LinearLayout.VERTICAL
        noteBox.background = Ui.rounded(0xFFF2F6FA.toInt(), 16, activity)
        noteBox.setPadding(dp(14), dp(12), dp(14), dp(12))
        noteBox.addView(W.text(activity, t("Note for your doctor", "डॉक्टर के लिए नोट"), 14f, Fx.SUB, medium = true))
        noteBox.addView(W.text(activity, r.doctorNote, 14.5f, Fx.INK).apply { setTextIsSelectable(true); setPadding(0, dp(4), 0, 0) })
        val copy = W.text(activity, t("Copy note", "नोट कॉपी करें"), 14f, Fx.INDIGO, medium = true)
        copy.setPadding(0, dp(8), 0, 0)
        copy.setOnClickListener { Ui.copy(activity, "Healix note", r.doctorNote) }
        noteBox.addView(copy)
        body.addView(noteBox, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(16)))

        body.addView(W.text(activity, t("Healix doesn't diagnose. This tells you how soon to get help, based on your answers. Saved to your record on this phone.",
            "हीलिक्स बीमारी नहीं बताती। यह आपके जवाबों से बताती है कि कितनी जल्दी मदद लें। आपके रिकॉर्ड में इसी फ़ोन पर सेव।"), 13f, Fx.SUB)
            .apply { setPadding(0, dp(12), 0, 0) })
        body.addView(W.pill(activity, t("Ask a question about this", "इसके बारे में सवाल पूछें"), false) {
            events.ask(t("About my ${SymptomCheck.areaName(a.area, false).lowercase()}: what else can I do at home?",
                "मेरी ${SymptomCheck.areaName(a.area, true)} के बारे में: घर पर और क्या कर सकते हैं?"))
        }, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(12)))

        body.alpha = 0f; body.scaleX = 0.97f; body.scaleY = 0.97f
        body.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(Fx.spring(1.1f)).setDuration(420).start()
        val say = title + ". " + r.care.first()
        events.finished(r.level, title, say)
        events.changed()
    }
}
