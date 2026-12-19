package com.sahayak.health.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The symptom check, drawn from Arav's design. With [page] it is a full screen: one question
 * at a time with a progress bar, chips for what's answered, big radio answers, Back and Next,
 * then "Your result" (level card, what to do now, watch for, note for the doctor) or the red
 * "Get emergency help now" screen. Without [page] it is the compact card inside the Ask chat,
 * where a tap answers at once. The rules live in core/SymptomCheck; this is only the screen.
 */
class SymptomFlow(
    private val activity: Activity,
    private val hindi: Boolean,
    startArea: Area?,
    private val said: String,
    prefillDuration: Duration?,
    private val events: Events,
    private val page: Boolean = false,
) {
    interface Events {
        fun changed() {}
        fun finished(level: Level, title: String, say: String) {}
        fun ask(question: String) {}
        fun call(number: String) {}
        fun close() {}
        fun openRecord() {}
    }

    private enum class Step { AREA, WHO, FLAG, DURATION, SEVERITY, CONDITIONS }

    val view: ViewGroup = if (page) FrameLayout(activity) else LinearLayout(activity)

    private val askedArea = startArea == null
    private val askedDuration = prefillDuration == null
    private var area: Area? = startArea
    private var age: AgeGroup? = null
    private var duration: Duration? = prefillDuration
    private var severity: Severity? = null
    private val flagsYes = LinkedHashSet<String>()
    private val notSure = LinkedHashSet<String>()
    private val conditions = LinkedHashSet<Condition>()
    private var flagIndex = 0
    private val history = ArrayList<() -> Unit>()
    private var finishedResult: SymptomCheck.Result? = null
    private var saved = false
    private var emergencyFlag: SymptomCheck.Flag? = null

    private var pageSelection: Any? = null
    private var sosMode = false

    // Inline (chat) parts.
    private val panel = K.column(activity)

    private fun dp(v: Int) = Ui.dp(activity, v)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)

    init {
        if (page) {
            view.setBackgroundColor(Color.WHITE)
            view.isClickable = true
        } else {
            val v = view as LinearLayout
            v.orientation = LinearLayout.VERTICAL
            v.background = K.card(activity, 20)
            v.setPadding(dp(12), dp(12), dp(12), dp(12))
            panel.background = Ui.rounded(Fx.CANVAS, 14, activity)
            panel.setPadding(dp(12), dp(12), dp(12), dp(12))
            v.addView(panel)
        }
        next()
    }

    /** Phone back button while this is open as a page: one step back, or close. */
    fun back(): Boolean {
        if (sosMode || finishedResult != null || emergencyFlag != null) { events.close(); return true }
        if (history.isEmpty()) { events.close(); return true }
        val undo = history.removeAt(history.size - 1); undo(); next()
        return true
    }

    // --- where we are ---------------------------------------------------------------------

    private fun current(): Step = when {
        area == null -> Step.AREA
        age == null -> Step.WHO
        flagIndex < SymptomCheck.flags(area!!).size -> Step.FLAG
        duration == null -> Step.DURATION
        severity == null -> Step.SEVERITY
        else -> Step.CONDITIONS
    }

    private fun total(): Int = (if (askedArea) 1 else 0) + 1 + (area?.let { SymptomCheck.flags(it).size } ?: 3) +
        (if (askedDuration) 1 else 0) + 2

    private fun number(): Int = history.size + 1

    private fun answeredChips(): List<String> {
        val out = ArrayList<String>()
        area?.let { out += SymptomCheck.areaName(it, hindi) }
        duration?.let { out += durationName(it) }
        severity?.let { out += when (it) { Severity.MILD -> t("Mild", "हल्की"); Severity.MODERATE -> t("Moderate", "मध्यम"); Severity.SEVERE -> t("Severe", "बहुत ज़्यादा") } }
        age?.let { out += ageShort(it) }
        return out
    }

    // --- questions ------------------------------------------------------------------------

    private class Opt(val label: String, val value: Any, val selected: Boolean = false)

    private fun next() {
        when (current()) {
            Step.AREA -> ask(t("What's bothering you most?", "सबसे ज़्यादा क्या तकलीफ़ है?"), null, false,
                Area.values().map { Opt(SymptomCheck.areaName(it, hindi), it) }) { v ->
                area = v as Area; flagIndex = 0; history += { area = null }; true
            }
            Step.WHO -> {
                val band = AppPrefs.ageBand(activity)
                val saved = AppPrefs.ageGroup(activity).let { s -> AgeGroup.values().firstOrNull { it.name == s } }
                val opts = ArrayList<Opt>()
                if (saved != null) opts += Opt(t("Me", "मैं") + (if (band.isNotBlank()) " (" + band.replace("-", "–") + ")" else " (" + ageShort(saved) + ")"), "me:" + saved.name, page)
                for (g in AgeGroup.values()) opts += Opt(ageName(g), g)
                ask(t("Who is this for?", "यह किसके लिए है?"), t("Age changes what's urgent.", "उम्र से तय होता है कि क्या ज़रूरी है।"), false, opts) { v ->
                    age = if (v is String) AgeGroup.valueOf(v.removePrefix("me:")) else v as AgeGroup
                    if (v is AgeGroup && saved == null && (v == AgeGroup.ADULT || v == AgeGroup.OLDER)) AppPrefs.setAgeGroup(activity, v.name)
                    history += { age = null }
                    true
                }
            }
            Step.FLAG -> {
                val list = SymptomCheck.flags(area!!)
                val fl = list[flagIndex]
                val opts = listOf(Opt(t("Yes", "हाँ"), "yes"), Opt(t("No", "नहीं"), "no"), Opt(t("Not sure", "पता नहीं"), "unsure"))
                ask(fl.text(hindi), if (flagIndex == 0) t("A few quick questions about warning signs.", "चेतावनी के लक्षणों के बारे में कुछ जल्दी सवाल।") else null, true, opts) { v ->
                    val idx = flagIndex
                    when (v) { "yes" -> flagsYes += fl.id; "unsure" -> notSure += fl.id }
                    flagIndex++
                    history += { flagIndex = idx; flagsYes -= fl.id; notSure -= fl.id; emergencyFlag = null }
                    if (v == "yes" && fl.level == Level.EMERGENCY) { emergencyFlag = fl; return@ask false }
                    true
                }
            }
            Step.DURATION -> ask(t("How long has this been going on?", "यह कब से है?"), null, false,
                listOf(Duration.TODAY, Duration.DAYS_1_3, Duration.DAYS_4_7, Duration.OVER_WEEK).map { Opt(durationName(it), it) }) { v ->
                duration = v as Duration; history += { duration = null }; true
            }
            Step.SEVERITY -> ask(t("How bad is it?", "तकलीफ़ कितनी है?"), null, false, listOf(
                Opt(t("Mild: I can do my usual things", "हल्की: रोज़ के काम कर पा रहे हैं"), Severity.MILD),
                Opt(t("Moderate: it gets in the way", "मध्यम: काम में रुकावट आती है"), Severity.MODERATE),
                Opt(t("Severe: I can hardly do anything", "बहुत ज़्यादा: कुछ कर नहीं पा रहे"), Severity.SEVERE))) { v ->
                severity = v as Severity; history += { severity = null }; true
            }
            Step.CONDITIONS -> askConditions()
        }
    }

    /** Shows one question. [apply] stores the answer and returns false to jump to the emergency screen. */
    private fun ask(question: String, sub: String?, warning: Boolean, opts: List<Opt>, apply: (Any) -> Boolean) {
        val go: (Any) -> Unit = { v -> if (apply(v)) next() else emergency() }
        if (page) pageQuestion(question, sub, warning, opts, go) else inlineQuestion(question, sub, opts, go)
    }

    private fun askConditions() {
        val opts = listOf(Condition.PREGNANT to t("Pregnant", "गर्भवती"), Condition.DIABETES to t("Diabetes", "डायबिटीज़"),
            Condition.HEART to t("Heart disease", "दिल की बीमारी"), Condition.BP to t("High BP", "हाई बीपी"),
            Condition.LUNG to t("Asthma or lung disease", "दमा या फेफड़े की बीमारी"))
        val q = t("Do any of these apply?", "क्या इनमें से कुछ लागू है?")
        val sub = t("Tap all that apply, then Next. Leave all off if none.", "जो लागू हों सब चुनें, फिर आगे। कोई नहीं तो ख़ाली छोड़ें।")
        if (page) {
            pageFrame(q, sub, false, { box ->
                for ((c, label) in opts) box.addView(choiceRow(label, c in conditions, square = true) { on -> if (on) conditions += c else conditions -= c }, K.lp(top = dp(12)))
            }, nextEnabled = true) { history += { }; finish() }
        } else {
            inlineFrame(q, sub) { box ->
                for ((c, label) in opts) {
                    val on = c in conditions
                    val b = inlineButton(label, on) { if (c in conditions) conditions -= c else conditions += c; askConditions() }
                    box.addView(b, K.lp(top = dp(8)))
                }
                val done = inlineButton(t("Done", "हो गया"), false, primary = true) { history += { }; finish() }
                box.addView(done, K.lp(top = dp(10)))
            }
        }
    }

    // --- page drawing ---------------------------------------------------------------------

    private fun pageQuestion(question: String, sub: String?, warning: Boolean, opts: List<Opt>, go: (Any) -> Unit) {
        pageSelection = opts.firstOrNull { it.selected }?.value
        val rows = ArrayList<Pair<Opt, LinearLayout>>()
        lateinit var nextBtn: View
        pageFrame(question, sub, warning, { box ->
            for (o in opts) {
                val row = choiceRow(o.label, o.selected, square = false) { _ ->
                    pageSelection = o.value
                    for ((oo, r) in rows) paintChoice(r, oo.value == o.value, false)
                    nextBtn.alpha = 1f
                }
                rows += o to row
                box.addView(row, K.lp(top = dp(12)))
            }
        }, nextEnabled = pageSelection != null, onNextView = { nextBtn = it }) {
            val v = pageSelection ?: return@pageFrame
            go(v)
        }
    }

    private fun pageFrame(question: String, sub: String?, warning: Boolean, build: (LinearLayout) -> Unit, nextEnabled: Boolean,
                          onNextView: (View) -> Unit = {}, onNext: () -> Unit) {
        view.removeAllViews()
        val col = K.column(activity)
        col.setPadding(dp(20), dp(14), dp(20), dp(24))

        val head = K.row(activity)
        val close = K.iconButton(activity, Ic.CLOSE, t("Close symptom check", "लक्षण जाँच बंद करें")) { events.close() }
        (close.layoutParams as LinearLayout.LayoutParams).marginStart = -dp(10)
        head.addView(close)
        head.addView(K.heading(activity, t("Symptom check", "लक्षण जाँच"), 17f), K.weight(start = dp(6)))
        head.addView(K.text(activity, t("${number()} of ${total()}", "${total()} में से ${number()}"), 13f, Fx.SUB, bold = true))
        col.addView(head, K.lp(h = dp(48)))
        val bar = K.Bar(activity)
        bar.fraction = number().toFloat() / total()
        col.addView(bar, K.lp(h = dp(6), top = dp(4)))

        val scroll = ScrollView(activity)
        scroll.isVerticalScrollBarEnabled = false
        val body = K.column(activity)
        val chips = answeredChips()
        if (chips.isNotEmpty()) {
            val flow = FlowRow(activity, dp(8))
            for (c in chips) flow.addView(K.chip(activity, c))
            body.addView(flow, K.lp(top = dp(20)))
        }
        if (warning) {
            val w = K.row(activity)
            w.addView(IconView(activity, Ic.ALERT, Fx.URGENT), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(8) })
            w.addView(K.text(activity, t("Warning sign question", "चेतावनी वाला सवाल"), 13f, Fx.URGENT, bold = true))
            body.addView(w, K.lp(top = dp(28)))
        }
        body.addView(K.heading(activity, question, 26f), K.lp(top = if (warning) dp(12) else dp(28)))
        if (sub != null) body.addView(K.text(activity, sub, 15f, Fx.SUB), K.lp(top = dp(12)))
        val box = K.column(activity)
        build(box)
        body.addView(box, K.lp(top = dp(16)))
        scroll.addView(body)
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = K.row(activity)
        val back = K.secondary(activity, t("Back", "पीछे"), height = 54) { back() }
        bottom.addView(back, K.weight(1f, dp(54)))
        val nextB = K.primary(activity, t("Next", "आगे"), height = 54) { onNext() }
        nextB.alpha = if (nextEnabled) 1f else 0.45f
        onNextView(nextB)
        bottom.addView(nextB, K.weight(2f, dp(54), dp(12)))
        col.addView(bottom, K.lp(top = dp(12)))
        col.addView(K.text(activity, t("Healix does not replace a doctor. In an emergency, call 112.", "हीलिक्स डॉक्टर की जगह नहीं लेती। इमरजेंसी में 112 पर फ़ोन करें।"), 12f, Fx.SUB)
            .apply { gravity = Gravity.CENTER }, K.lp(top = dp(14)))
        view.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        body.alpha = 0f; body.translationX = dp(24).toFloat()
        body.animate().alpha(1f).translationX(0f).setInterpolator(Fx.spring(0.8f)).setDuration(360).start()
    }

    /** A big radio (or tick box) answer row. */
    private fun choiceRow(label: String, on: Boolean, square: Boolean, onTap: (Boolean) -> Unit): LinearLayout {
        val row = K.row(activity)
        row.minimumHeight = dp(60)
        row.setPadding(dp(18), dp(12), dp(18), dp(12))
        val mark = View(activity)
        row.addView(mark, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(14) })
        row.addView(K.text(activity, label, 17f, Fx.INK, bold = true), K.weight())
        row.tag = square
        paintChoice(row, on, square)
        row.isClickable = true
        Fx.pressable(row)
        var state = on
        row.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            state = if (square) !state else true
            if (square) paintChoice(row, state, true)
            row.scaleX = 0.97f; row.scaleY = 0.97f
            row.animate().scaleX(1f).scaleY(1f).setInterpolator(Fx.spring(2f)).setDuration(260).start()
            onTap(state)
        }
        return row
    }

    private fun paintChoice(row: LinearLayout, on: Boolean, square: Boolean) {
        row.background = Ui.rounded(if (on) Fx.BLUE_SOFT else Color.WHITE, 16, activity, if (on) Fx.INDIGO else Fx.FIELD)
        if (on) (row.background as GradientDrawable).setStroke(dp(2), Fx.INDIGO)
        val mark = row.getChildAt(0)
        val d = GradientDrawable()
        if (square) {
            d.setCornerRadius(dp(6).toFloat())
            if (on) d.setColor(Fx.INDIGO) else d.setStroke(dp(2), 0xFF9AABC2.toInt())
        } else {
            d.setShape(GradientDrawable.OVAL)
            d.setColor(Color.WHITE)
            d.setStroke(if (on) dp(7) else dp(2), if (on) Fx.INDIGO else 0xFF9AABC2.toInt())
        }
        mark.background = d
        row.contentDescription = (row.getChildAt(1) as TextView).text.toString() + if (on) t(", selected", ", चुना गया") else ""
    }

    // --- inline drawing ---------------------------------------------------------------------

    private fun inlineFrame(question: String, sub: String?, build: (LinearLayout) -> Unit) {
        panel.removeAllViews()
        val top = K.row(activity)
        top.addView(K.text(activity, t("Symptom check", "लक्षण जाँच") + (area?.let { " · " + SymptomCheck.areaName(it, hindi) } ?: ""), 12f, Fx.SUB, bold = true), K.weight())
        top.addView(K.text(activity, t("${number()} of ${total()}", "${total()} में से ${number()}"), 12f, Fx.SUB, bold = true))
        panel.addView(top)
        panel.addView(K.text(activity, question, 15f, Fx.INK, bold = true), K.lp(top = dp(10)))
        if (sub != null) panel.addView(K.text(activity, sub, 13f, Fx.SUB), K.lp(top = dp(4)))
        val box = K.column(activity)
        build(box)
        panel.addView(box, K.lp(top = dp(4)))
        if (history.isNotEmpty()) {
            val b = K.text(activity, t("Back", "पीछे"), 14f, Fx.SUB, bold = true)
            b.setPadding(0, dp(10), dp(16), 0)
            b.setOnClickListener { back() }
            panel.addView(b)
        }
        panel.alpha = 0f; panel.translationX = dp(18).toFloat()
        panel.animate().alpha(1f).translationX(0f).setInterpolator(Fx.spring(0.8f)).setDuration(320).start()
        events.changed()
    }

    private fun inlineQuestion(question: String, sub: String?, opts: List<Opt>, go: (Any) -> Unit) = inlineFrame(question, sub) { box ->
        if (opts.size == 3 && opts.all { it.label.length <= 12 }) {
            val r = K.row(activity)
            opts.forEachIndexed { i, o ->
                r.addView(inlineButton(o.label, false) { go(o.value) }.apply { (getChildAt(0) as TextView).gravity = Gravity.CENTER; setGravity(Gravity.CENTER) },
                    K.weight(h = dp(44), start = if (i > 0) dp(8) else 0))
            }
            box.addView(r, K.lp(top = dp(8)))
        } else for (o in opts) box.addView(inlineButton(o.label, o.selected) { go(o.value) }, K.lp(top = dp(8)))
    }

    private fun inlineButton(label: String, on: Boolean, primary: Boolean = false, onClick: () -> Unit): LinearLayout {
        val b = K.row(activity)
        b.minimumHeight = dp(44)
        b.setPadding(dp(12), dp(8), dp(12), dp(8))
        b.background = when {
            primary -> Ui.rounded(Fx.NAVY, 12, activity)
            on -> Ui.rounded(Fx.BLUE_SOFT, 12, activity, Fx.INDIGO)
            else -> Ui.rounded(Color.WHITE, 12, activity, Fx.FIELD)
        }
        b.addView(K.text(activity, label, 14f, if (primary) Color.WHITE else Fx.INK, bold = true))
        if (primary) b.setGravity(Gravity.CENTER)
        b.contentDescription = label
        Fx.pressable(b)
        b.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        return b
    }

    // --- names --------------------------------------------------------------------------------

    private fun durationName(d: Duration) = when (d) {
        Duration.TODAY -> t("Started today", "आज से")
        Duration.DAYS_1_3 -> t("1 to 3 days", "1 से 3 दिन")
        Duration.DAYS_4_7 -> t("4 to 7 days", "4 से 7 दिन")
        Duration.OVER_WEEK -> t("More than a week", "एक हफ़्ते से ज़्यादा")
    }

    private fun ageName(g: AgeGroup) = when (g) {
        AgeGroup.UNDER_5 -> t("A child under 5", "5 साल से छोटा बच्चा")
        AgeGroup.CHILD -> t("A child 5 to 17", "5 से 17 साल का बच्चा")
        AgeGroup.ADULT -> t("Someone 18 to 59", "18 से 59 साल के व्यक्ति")
        AgeGroup.OLDER -> t("Someone 60 or older", "60 या ज़्यादा उम्र के व्यक्ति")
    }

    private fun ageShort(g: AgeGroup) = when (g) {
        AgeGroup.UNDER_5 -> t("Under 5", "5 से कम")
        AgeGroup.CHILD -> t("Age 5–17", "5–17 साल")
        AgeGroup.ADULT -> t("Age 18–59", "18–59 साल")
        AgeGroup.OLDER -> t("Age 60+", "60+ साल")
    }

    // --- the result ---------------------------------------------------------------------------

    private fun answers() = SymptomCheck.Answers(area ?: Area.OTHER, age ?: AgeGroup.ADULT, duration ?: Duration.TODAY,
        severity ?: Severity.MODERATE, flagsYes.toSet(), if (conditions.isEmpty()) setOf(Condition.NONE) else conditions.toSet(), said)

    private fun notSureLines(): List<String> {
        val a = area ?: return emptyList()
        return SymptomCheck.flags(a).filter { it.id in notSure }.map { it.text(hindi) }
    }

    private fun note(r: SymptomCheck.Result): String {
        val unsure = notSureLines()
        return if (unsure.isEmpty()) r.doctorNote else r.doctorNote + " " + t("Not sure about: ", "पक्का नहीं: ") + unsure.joinToString("; ")
    }

    private fun save(r: SymptomCheck.Result) {
        if (saved) return
        saved = true
        HealthLog.addSymptom(activity, (area ?: Area.OTHER).name, r.level.name, note(r))
    }

    private fun emergency() {
        val a = answers()
        val r = SymptomCheck.assess(a, hindi)
        finishedResult = r
        save(r)
        val title = SymptomCheck.levelTitle(Level.EMERGENCY, hindi)
        events.finished(Level.EMERGENCY, title, t("Get emergency help now. Call 112.", "अभी इमरजेंसी मदद लें। 112 पर फ़ोन करें।"))
        if (page) emergencyPage(r) else inlineResult(r)
    }

    private fun finish() {
        val r = SymptomCheck.assess(answers(), hindi)
        finishedResult = r
        if (!page || r.level == Level.EMERGENCY) save(r)
        val title = SymptomCheck.levelTitle(r.level, hindi)
        events.finished(r.level, title, title + ". " + r.care.first())
        when {
            page && r.level == Level.EMERGENCY -> emergencyPage(r)
            page -> resultPage(r)
            else -> inlineResult(r)
        }
    }

    private fun share(text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        try { activity.startActivity(Intent.createChooser(i, t("Share the note", "नोट भेजें"))) } catch (_: Exception) {}
    }

    /** The coloured level card: shape, label, title, why, and the three-step scale. */
    private fun levelCard(r: SymptomCheck.Result, compact: Boolean): View {
        val lk = K.look(r.level, hindi)
        val card = K.column(activity)
        card.background = Ui.rounded(lk.bg, if (compact) 16 else 24, activity, lk.line)
        card.setPadding(dp(if (compact) 14 else 20), dp(if (compact) 14 else 20), dp(if (compact) 14 else 20), dp(if (compact) 14 else 20))
        val top = K.row(activity)
        val shape = K.Shape(activity, r.level, big = true)
        top.addView(shape, LinearLayout.LayoutParams(dp(if (compact) 40 else 56), dp(if (compact) 38 else 52)))
        shape.scaleX = 0.3f; shape.scaleY = 0.3f; shape.alpha = 0f
        shape.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(160).setInterpolator(Fx.spring(2.2f)).setDuration(520).start()
        val words = K.column(activity)
        words.setPadding(dp(14), 0, 0, 0)
        words.addView(K.eyebrow(activity, lk.label, lk.fg))
        words.addView(K.heading(activity, headline(r.level), if (compact) 17f else 20f, lk.titleColor), K.lp(top = dp(4)))
        top.addView(words, K.weight())
        card.addView(top)
        val why = r.because.joinToString(" ")
        if (why.isNotBlank()) card.addView(K.text(activity, why, if (compact) 14f else 15f, lk.bodyColor), K.lp(top = dp(12)))
        if (!compact) {
            val scale = K.row(activity)
            val steps = listOf(Level.SELF_CARE to t("Care at home", "घर पर देखभाल"), Level.DOCTOR_SOON to t("Doctor soon", "जल्द डॉक्टर"), Level.EMERGENCY to t("Emergency", "इमरजेंसी"))
            val here = when (r.level) { Level.SELF_CARE -> 0; Level.DOCTOR_SOON, Level.DOCTOR_TODAY -> 1; Level.EMERGENCY -> 2 }
            steps.forEachIndexed { i, (lv, label) ->
                val c = K.column(activity)
                c.setGravity(Gravity.CENTER_HORIZONTAL)
                c.setPadding(dp(4), dp(10), dp(4), dp(10))
                c.background = Ui.rounded(Color.WHITE, 12, activity)
                if (i == here) (c.background as GradientDrawable).setStroke(dp(2), lk.fg) else c.alpha = 0.85f
                c.addView(K.Shape(activity, lv), LinearLayout.LayoutParams(dp(16), dp(16)))
                c.addView(K.text(activity, label, 12f, if (i == here) lk.titleColor else Fx.SUB2, bold = i == here).apply { gravity = Gravity.CENTER }, K.lp(top = dp(6)))
                scale.addView(c, K.weight(start = if (i > 0) dp(6) else 0))
            }
            card.addView(scale, K.lp(top = dp(14)))
        }
        return card
    }

    private fun headline(l: Level) = when (l) {
        Level.SELF_CARE -> t("You can look after this at home", "इसकी देखभाल घर पर कर सकते हैं")
        Level.DOCTOR_SOON -> t("See a doctor in the next 1–2 days", "अगले 1–2 दिन में डॉक्टर को दिखाएँ")
        Level.DOCTOR_TODAY -> t("See a doctor today", "आज ही डॉक्टर को दिखाएँ")
        Level.EMERGENCY -> t("Get emergency help now", "अभी इमरजेंसी मदद लें")
    }

    private fun whiteCard(title: String, sub: String? = null, icon: View? = null): LinearLayout {
        val c = K.column(activity)
        c.background = K.card(activity, 20)
        c.setPadding(dp(18), dp(18), dp(18), dp(18))
        val h = K.row(activity)
        if (icon != null) h.addView(icon)
        h.addView(K.heading(activity, title, 17f), K.weight(start = if (icon != null) dp(10) else 0))
        c.addView(h)
        if (sub != null) c.addView(K.text(activity, sub, 14f, Fx.SUB), K.lp(top = dp(4)))
        return c
    }

    private fun doRows(card: LinearLayout, items: List<String>) {
        for (s in items) {
            val r = K.row(activity, Gravity.TOP)
            r.addView(Icons.box(activity, Ic.CHECK, Fx.TEAL, 15, 26, Ui.rounded(Fx.GOOD_BG, 13, activity)), LinearLayout.LayoutParams(dp(26), dp(26)))
            r.addView(K.text(activity, s, 15f, Fx.INK), K.weight(start = dp(12)))
            card.addView(r, K.lp(top = dp(12)))
        }
    }

    private fun watchRows(card: LinearLayout, items: List<String>) {
        for (s in items) {
            val r = K.row(activity)
            r.addView(IconView(activity, Ic.ALERT, Fx.URGENT), LinearLayout.LayoutParams(dp(20), dp(20)))
            r.addView(K.text(activity, s, 15f, Fx.INK), K.weight(start = dp(12)))
            card.addView(r, K.lp(top = dp(12)))
        }
    }

    private fun noteCard(r: SymptomCheck.Result, compact: Boolean): View {
        val c = whiteCard(t("Note for your doctor", "डॉक्टर के लिए नोट"), null, K.tile(activity, Ic.FILE, Fx.INDIGO, Fx.INFO_BG, 36, 20, 10))
        val txt = note(r)
        val n = K.text(activity, txt, 14f, Fx.SUB2)
        n.setTextIsSelectable(true)
        n.background = Ui.rounded(Fx.CANVAS, 12, activity)
        n.setPadding(dp(14), dp(12), dp(14), dp(12))
        c.addView(n, K.lp(top = dp(12)))
        val r2 = K.row(activity)
        r2.addView(K.small(activity, t("Copy", "कॉपी"), Ic.COPY) { Ui.copy(activity, "Healix note", txt) }, K.weight(h = dp(46)))
        r2.addView(K.small(activity, t("Share", "भेजें"), Ic.SHARE) { share(txt) }, K.weight(h = dp(46), start = dp(10)))
        c.addView(r2, K.lp(top = dp(12)))
        if (compact) c.background = null
        if (compact) c.setPadding(0, dp(6), 0, 0)
        return c
    }

    /** "Medicine for fever" etc., opened in Ask, for levels where home care fits. */
    private fun medicineQuestion(r: SymptomCheck.Result): String? {
        if (r.level != Level.SELF_CARE && r.level != Level.DOCTOR_SOON) return null
        val what = when (area) {
            Area.FEVER -> t("fever", "बुखार")
            Area.HEADACHE -> t("headache", "सिर दर्द")
            Area.COUGH_COLD -> t("cough and cold", "खाँसी-ज़ुकाम")
            Area.BODY_PAIN -> t("body pain", "बदन दर्द")
            else -> return null
        }
        val who = when {
            age == AgeGroup.UNDER_5 || age == AgeGroup.CHILD -> t(" for my child", " बच्चे के लिए")
            else -> ""
        }
        val preg = if (Condition.PREGNANT in conditions) t(" I am pregnant.", " मैं गर्भवती हूँ।") else ""
        return t("Which medicine for $what$who?$preg", "$what$who कौन सी दवा?$preg")
    }

    private fun resultPage(r: SymptomCheck.Result) {
        view.removeAllViews()
        view.setBackgroundColor(Fx.CANVAS)
        val scroll = ScrollView(activity)
        val col = K.column(activity)
        col.setPadding(dp(20), dp(14), dp(20), dp(24))
        val head = K.row(activity)
        val close = K.iconButton(activity, Ic.CLOSE, t("Close", "बंद करें")) { events.close() }
        (close.layoutParams as LinearLayout.LayoutParams).marginStart = -dp(10)
        head.addView(close)
        head.addView(K.heading(activity, t("Your result", "आपका नतीजा"), 17f), K.weight(start = dp(6)))
        val whenText = SymptomCheck.areaName(area ?: Area.OTHER, hindi) + " · " + t("today ", "आज ") + SimpleDateFormat("h:mm a", Locale("en", "IN")).format(Date())
        head.addView(K.text(activity, whenText, 13f, Fx.SUB))
        col.addView(head, K.lp(h = dp(48)))

        val lc = levelCard(r, false)
        col.addView(lc, K.lp(top = dp(10)))
        Fx.enter(lc, 40)
        val todo = whiteCard(t("What to do now", "अभी क्या करें"))
        doRows(todo, r.care)
        col.addView(todo, K.lp(top = dp(16)))
        val watch = whiteCard(t("Watch for", "इन पर नज़र रखें"), t("Get emergency help at once if you notice:", "इनमें से कुछ भी दिखे तो तुरंत इमरजेंसी मदद लें:"))
        watchRows(watch, r.watchFor)
        val unsure = notSureLines()
        if (unsure.isNotEmpty()) watch.addView(K.text(activity, t("You weren't sure about: ", "आप पक्का नहीं थे: ") + unsure.joinToString("; ") +
            t(". If it turns out to be yes, get help at once.", "। अगर जवाब हाँ हो, तो तुरंत मदद लें।"), 14f, Fx.WATCH, bold = true), K.lp(top = dp(14)))
        col.addView(watch, K.lp(top = dp(16)))
        col.addView(noteCard(r, false), K.lp(top = dp(16)))
        lateinit var saveBtn: LinearLayout
        saveBtn = K.primary(activity, t("Save to my record", "मेरे रिकॉर्ड में सेव करें")) {
            save(r)
            ((saveBtn.getChildAt(saveBtn.childCount - 1)) as TextView).text = t("Saved · open my record", "सेव हो गया · रिकॉर्ड खोलें")
            events.openRecord()
        }
        col.addView(saveBtn, K.lp(h = dp(56), top = dp(16)))
        medicineQuestion(r)?.let { q ->
            col.addView(K.secondary(activity, t("Medicines that may help", "कौन सी दवा मदद कर सकती है"), Ic.PILL) { save(r); events.ask(q) }, K.lp(h = dp(52), top = dp(10)))
        }
        col.addView(K.link(activity, t("Ask Healix about this", "इसके बारे में हीलिक्स से पूछें")) {
            save(r)
            events.ask(t("About my ${SymptomCheck.areaName(area ?: Area.OTHER, false).lowercase()}: what else can I do at home?",
                "मेरी ${SymptomCheck.areaName(area ?: Area.OTHER, true)} के बारे में: घर पर और क्या कर सकते हैं?"))
        }.apply { gravity = Gravity.CENTER }, K.lp(top = dp(6)))
        col.addView(K.text(activity, t("This is guidance, not a diagnosis.", "यह सलाह है, बीमारी की पहचान नहीं।"), 12f, Fx.SUB).apply { gravity = Gravity.CENTER }, K.lp(top = dp(6)))
        for (i in 2 until col.childCount) Fx.enter(col.getChildAt(i), 90L * i)
        scroll.addView(col)
        view.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** The SOS button: the emergency page straight away, with no questions. */
    fun sos() { sosMode = true; finishedResult = null; emergencyPage(null) }

    private fun emergencyPage(r: SymptomCheck.Result?) {
        view.removeAllViews()
        view.setBackgroundColor(Color.WHITE)
        val scroll = ScrollView(activity)
        val col = K.column(activity)
        val top = K.column(activity)
        top.background = GradientDrawable().apply {
            setColor(Fx.URGENT)
            val rr = dp(28).toFloat(); setCornerRadii(floatArrayOf(0f, 0f, 0f, 0f, rr, rr, rr, rr))
        }
        top.setPadding(dp(22), dp(16), dp(22), dp(26))
        val bar = K.row(activity)
        bar.addView(K.eyebrow(activity, t("Emergency", "इमरजेंसी"), Color.WHITE).apply { letterSpacing = 0.1f }, K.weight())
        val close = K.iconButton(activity, Ic.CLOSE, t("Close", "बंद करें"), Color.WHITE) { events.close() }
        (close.layoutParams as LinearLayout.LayoutParams).marginEnd = -dp(10)
        bar.addView(close)
        top.addView(bar, K.lp(h = dp(44)))
        val badge = FrameLayout(activity)
        badge.background = Ui.rounded(Color.WHITE, 12, activity)
        badge.addView(View(activity).apply { background = Ui.rounded(Fx.RED, 6, activity) }, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
        badge.contentDescription = t("Red square: emergency", "लाल चौकोर: इमरजेंसी")
        top.addView(badge, LinearLayout.LayoutParams(dp(64), dp(64)).apply { topMargin = dp(16) })
        top.addView(K.heading(activity, t("Get emergency help now", "अभी इमरजेंसी मदद लें"), 30f, Color.WHITE), K.lp(top = dp(16)))
        val why = emergencyFlag?.let { t("You answered yes to: “", "आपने हाँ कहा: “") + it.text(hindi) + "” " } ?: ""
        val line = if (sosMode) t("If someone is badly hurt, can't breathe, has chest pain, has fainted or is very unwell, call 112 now.",
            "अगर किसी को गंभीर चोट है, साँस नहीं आ रही, सीने में दर्द है, बेहोश हैं या बहुत बीमार हैं, तो अभी 112 पर फ़ोन करें।")
            else why + t("This can be a sign of a serious problem that needs care right away.", "यह किसी गंभीर समस्या का संकेत हो सकता है जिसे तुरंत इलाज चाहिए।")
        top.addView(K.text(activity, line, 16f, 0xFFFFE3E3.toInt()), K.lp(top = dp(16)))
        col.addView(top)
        Fx.enter(top, 0)

        val acts = K.column(activity)
        acts.setPadding(dp(20), dp(22), dp(20), 0)
        acts.addView(K.danger(activity, t("Call 112", "112 पर फ़ोन करें"), Ic.PHONE) { events.call("112") }, K.lp(h = dp(64)))
        val two = K.row(activity)
        if (r != null) {
            val txt = note(r)
            two.addView(K.small(activity, t("Share my note", "नोट भेजें"), Ic.SHARE) { share(txt) }, K.weight(h = dp(52)))
        } else {
            two.addView(K.small(activity, t("Tele-MANAS 14416", "टेली-मानस 14416"), Ic.PHONE) { events.call("14416") }, K.weight(h = dp(52)))
        }
        two.addView(K.small(activity, t("Call family", "परिवार को फ़ोन"), Ic.USERS) { events.call("") }, K.weight(h = dp(52), start = dp(10)))
        acts.addView(two, K.lp(top = dp(12)))
        col.addView(acts)

        val wait = K.column(activity)
        wait.background = Ui.rounded(Fx.CANVAS, 20, activity)
        wait.setPadding(dp(18), dp(18), dp(18), dp(18))
        wait.addView(K.heading(activity, t("While you wait", "इंतज़ार करते समय"), 17f))
        listOf(t("Do not drive yourself.", "ख़ुद गाड़ी न चलाएँ।"), t("Sit or lie down somewhere safe.", "किसी सुरक्षित जगह बैठें या लेटें।"),
            t("Ask someone to stay with you and unlock the door.", "किसी को साथ रहने को कहें और दरवाज़ा खोल दें।"),
            if (sosMode) t("Feeling unsafe or thinking of harming yourself? Tele-MANAS 14416 is free, any time.", "असुरक्षित महसूस कर रहे हैं या ख़ुद को नुकसान पहुँचाने के विचार? टेली-मानस 14416 मुफ़्त है, कभी भी।")
            else t("Show the ambulance team your Healix note.", "एम्बुलेंस टीम को अपना हीलिक्स नोट दिखाएँ।")).forEachIndexed { i, s ->
            val r2 = K.row(activity, Gravity.TOP)
            r2.addView(K.text(activity, "${i + 1}", 15f, Fx.URGENT, bold = true), LinearLayout.LayoutParams(dp(14), ViewGroup.LayoutParams.WRAP_CONTENT))
            r2.addView(K.text(activity, s, 15f, Fx.INK), K.weight(start = dp(12)))
            wait.addView(r2, K.lp(top = dp(12)))
        }
        col.addView(wait, K.lp(top = dp(22)).apply { marginStart = dp(20); marginEnd = dp(20) })
        if (emergencyFlag != null && !sosMode) {
            col.addView(K.link(activity, t("I answered by mistake · go back", "ग़लती से जवाब दिया · वापस जाएँ")) {
                finishedResult = null
                if (history.isNotEmpty()) { val undo = history.removeAt(history.size - 1); undo() }
                emergencyFlag = null
                next()
            }.apply { gravity = Gravity.CENTER }, K.lp(top = dp(16)))
        }
        col.addView(View(activity), K.lp(h = dp(24)))
        scroll.addView(col)
        view.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** The result inside the chat card. */
    private fun inlineResult(r: SymptomCheck.Result) {
        panel.removeAllViews()
        panel.background = null
        panel.setPadding(0, 0, 0, 0)
        val lc = levelCard(r, true)
        panel.addView(lc)
        if (r.level == Level.EMERGENCY) {
            panel.addView(K.danger(activity, t("Call 112 now", "अभी 112 पर फ़ोन करें"), Ic.PHONE, 56) { events.call("112") }, K.lp(h = dp(56), top = dp(10)))
        }
        val todo = K.column(activity)
        todo.addView(K.heading(activity, t("What to do now", "अभी क्या करें"), 16f))
        doRows(todo, r.care)
        panel.addView(todo, K.lp(top = dp(16)))
        val watch = K.column(activity)
        watch.addView(K.heading(activity, t("Get help at once if you notice", "इनमें से कुछ भी दिखे तो तुरंत मदद लें"), 16f))
        watchRows(watch, r.watchFor)
        val unsure = notSureLines()
        if (unsure.isNotEmpty()) watch.addView(K.text(activity, t("You weren't sure about: ", "आप पक्का नहीं थे: ") + unsure.joinToString("; "), 14f, Fx.WATCH, bold = true), K.lp(top = dp(10)))
        panel.addView(watch, K.lp(top = dp(16)))
        panel.addView(noteCard(r, true), K.lp(top = dp(14)))
        panel.addView(K.text(activity, t("Healix doesn't diagnose. Saved to your record on this phone.", "हीलिक्स बीमारी नहीं बताती। आपके रिकॉर्ड में इसी फ़ोन पर सेव।"), 12.5f, Fx.SUB), K.lp(top = dp(12)))
        medicineQuestion(r)?.let { q -> panel.addView(K.link(activity, t("Medicines that may help", "कौन सी दवा मदद कर सकती है")) { events.ask(q) }) }
        panel.addView(K.link(activity, t("Ask a question about this", "इसके बारे में सवाल पूछें")) {
            events.ask(t("About my ${SymptomCheck.areaName(area ?: Area.OTHER, false).lowercase()}: what else can I do at home?",
                "मेरी ${SymptomCheck.areaName(area ?: Area.OTHER, true)} के बारे में: घर पर और क्या कर सकते हैं?"))
        })
        panel.alpha = 0f; panel.scaleX = 0.97f; panel.scaleY = 0.97f
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(Fx.spring(1.1f)).setDuration(420).start()
        events.changed()
    }
}
