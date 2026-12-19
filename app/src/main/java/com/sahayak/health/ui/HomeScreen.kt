package com.sahayak.health.ui

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.sahayak.health.app.AppPrefs
import com.sahayak.health.app.EngineHolder
import com.sahayak.health.app.FitnessStore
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
 * Today: how you feel (the symptom check), quick phone checks, your latest readings and
 * today's activity. Everything works while the assistant is still getting ready.
 */
class HomeScreen(
    private val activity: Activity,
    private val actions: Actions,
) : Screen {
    interface Actions {
        fun symptomCheck()
        fun runCheck(kind: LabIntent.Kind)
        fun showTab(index: Int)
        fun settings()
        fun sos()
        fun speak()
    }

    override val view = FrameLayout(activity)
    private val scroll = ScrollView(activity)
    private val col = LinearLayout(activity)
    private val status = TextView(activity)
    private val latestBox = LinearLayout(activity)
    private val todayBox = LinearLayout(activity)
    private var built = false

    private fun dp(v: Int) = Ui.dp(activity, v)
    private val hindi get() = AppPrefs.hindiUi(activity)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)

    init {
        view.setBackgroundColor(Fx.CANVAS)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18), dp(8), dp(18), dp(28))
        scroll.addView(col)
        scroll.isVerticalScrollBarEnabled = false
        view.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun build() {
        built = true
        col.removeAllViews()
        // --- header -----------------------------------------------------------------
        val top = LinearLayout(activity)
        top.orientation = LinearLayout.HORIZONTAL
        top.setGravity(Gravity.CENTER_VERTICAL)
        top.setPadding(0, dp(6), 0, dp(6))
        val logo = ImageView(activity)
        logo.setImageResource(activity.resources.getIdentifier("healix_mark", "drawable", activity.packageName))
        logo.contentDescription = "Healix"
        top.addView(logo, LinearLayout.LayoutParams(dp(36), dp(36)))
        val names = LinearLayout(activity)
        names.orientation = LinearLayout.VERTICAL
        names.setPadding(dp(10), 0, 0, 0)
        names.addView(W.text(activity, "Healix", 20f, Fx.NAVY, medium = true))
        status.textSize = 12.5f
        status.setTextColor(Fx.SUB)
        names.addView(status)
        top.addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sos = W.text(activity, "SOS", 14f, Fx.URGENT, medium = true)
        sos.gravity = Gravity.CENTER
        sos.background = Ui.rounded(Fx.URGENT_BG, 18, activity, 0x33C0262D)
        sos.contentDescription = t("Emergency help", "इमरजेंसी मदद")
        Fx.pressable(sos)
        sos.setOnClickListener { actions.sos() }
        top.addView(sos, LinearLayout.LayoutParams(dp(58), dp(38)).apply { marginEnd = dp(8) })
        val gear = Icons.box(activity, Ic.GEAR, Fx.INK, 22, 40, Ui.rounded(Color.WHITE, 20, activity, Fx.GLASS_LINE))
        gear.contentDescription = t("Settings", "सेटिंग")
        Fx.pressable(gear)
        gear.setOnClickListener { actions.settings() }
        top.addView(gear, LinearLayout.LayoutParams(dp(40), dp(40)))
        col.addView(top)

        // --- greeting -------------------------------------------------------------------
        val day = SimpleDateFormat("EEEE, d MMMM", if (hindi) Locale("hi", "IN") else Locale("en", "IN")).format(Date())
        col.addView(W.text(activity, day, 14f, Fx.SUB).apply { setPadding(dp(2), dp(18), 0, 0) })
        col.addView(W.text(activity, greeting(), 28f, Fx.NAVY, medium = true).apply { setPadding(dp(2), dp(2), 0, 0); letterSpacing = -0.01f })

        // --- how are you feeling --------------------------------------------------------
        val hero = LinearLayout(activity)
        hero.orientation = LinearLayout.VERTICAL
        hero.background = W.brand(activity, 26)
        hero.elevation = dp(4).toFloat()
        hero.setPadding(dp(20), dp(20), dp(20), dp(18))
        hero.addView(W.text(activity, t("How are you feeling today?", "आज आप कैसा महसूस कर रहे हैं?"), 22f, Color.WHITE, medium = true))
        hero.addView(W.text(activity, t("Answer a few questions. Healix tells you how soon to see a doctor and what to do now.",
            "कुछ सवालों के जवाब दें। हीलिक्स बताएगी कि डॉक्टर को कितनी जल्दी दिखाएँ और अभी क्या करें।"), 15f, 0xE6FFFFFF.toInt())
            .apply { setPadding(0, dp(6), 0, dp(14)) })
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        val start = W.text(activity, t("Check a symptom", "लक्षण जाँचें"), 16f, Fx.NAVY, medium = true)
        start.gravity = Gravity.CENTER
        start.background = Ui.rounded(Color.WHITE, 24, activity)
        Fx.pressable(start)
        start.setOnClickListener { actions.symptomCheck() }
        row.addView(start, LinearLayout.LayoutParams(0, dp(48), 1f))
        val mic = Icons.box(activity, Ic.MIC, Color.WHITE, 22, 48, Ui.rounded(0x33FFFFFF, 24, activity, 0x66FFFFFF))
        mic.contentDescription = t("Tell Healix by voice", "बोलकर बताइए")
        Fx.pressable(mic)
        mic.setOnClickListener { actions.speak() }
        row.addView(mic, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(10) })
        hero.addView(row)
        col.addView(hero, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(16)))
        Fx.enter(hero, 60)

        // --- quick checks ---------------------------------------------------------------------
        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.BOTTOM)
        head.addView(W.section(activity, t("Check with your phone", "फ़ोन से जाँच")), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val all = W.text(activity, t("All checks ›", "सभी जाँचें ›"), 14f, Fx.INDIGO, medium = true)
        all.setPadding(dp(8), 0, 0, dp(10))
        all.setOnClickListener { actions.showTab(1) }
        head.addView(all)
        col.addView(head)
        val quick = listOf("pulse_finger", "breathing", "walk_test", "balance", "steadiness", "reaction").mapNotNull { Catalog.byKey(it) }
        var r: LinearLayout? = null
        quick.forEachIndexed { i, ch ->
            if (i % 3 == 0) { r = LinearLayout(activity); r!!.orientation = LinearLayout.HORIZONTAL
                col.addView(r, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (i == 0) 0 else dp(10))) }
            val tile = LinearLayout(activity)
            tile.orientation = LinearLayout.VERTICAL
            tile.setGravity(Gravity.CENTER_HORIZONTAL)
            tile.background = W.card(activity, 20)
            tile.setPadding(dp(6), dp(14), dp(6), dp(12))
            tile.addView(Icons.box(activity, ch.icon, Fx.INDIGO, 22, 44, Ui.rounded(Fx.INFO_BG, 22, activity)), LinearLayout.LayoutParams(dp(44), dp(44)))
            val name = W.text(activity, shortName(ch), 13.5f, Fx.INK)
            name.gravity = Gravity.CENTER
            name.maxLines = 2
            name.setPadding(0, dp(8), 0, 0)
            tile.addView(name)
            tile.contentDescription = t(ch.en, ch.hi)
            Fx.pressable(tile)
            tile.setOnClickListener { actions.runCheck(ch.kind) }
            r!!.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { if (i % 3 != 2) marginEnd = dp(10) })
            Fx.enter(tile, 120L + 40L * i)
        }

        // --- latest and today -------------------------------------------------------------
        col.addView(W.section(activity, t("Your latest", "आपके ताज़ा नतीजे")))
        latestBox.orientation = LinearLayout.VERTICAL
        col.addView(latestBox)
        col.addView(W.section(activity, t("Today", "आज")))
        todayBox.orientation = LinearLayout.VERTICAL
        col.addView(todayBox)
        val privacy = LinearLayout(activity)
        privacy.orientation = LinearLayout.HORIZONTAL
        privacy.setGravity(Gravity.CENTER)
        privacy.setPadding(0, dp(22), 0, 0)
        privacy.addView(IconView(activity, Ic.LOCK, Fx.SUB), LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(6) })
        privacy.addView(W.text(activity, t("Works offline. Your health record stays on this phone.", "बिना इंटरनेट चलता है। आपका रिकॉर्ड इसी फ़ोन में रहता है।"), 13f, Fx.SUB))
        col.addView(privacy)
    }

    private fun shortName(ch: CheckInfo): String = when (ch.kind) {
        LabIntent.Kind.FINGER_PULSE -> t("Heart rate", "धड़कन")
        LabIntent.Kind.BREATHING -> t("Breathing", "साँस")
        LabIntent.Kind.WALK_TEST -> t("Walk test", "चलना")
        LabIntent.Kind.BALANCE -> t("Balance", "संतुलन")
        LabIntent.Kind.STEADINESS -> t("Steady hands", "हाथ की स्थिरता")
        LabIntent.Kind.REACTION -> t("Reaction", "प्रतिक्रिया")
        else -> t(ch.en, ch.hi)
    }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 4..11 -> t("Good morning", "सुप्रभात")
            in 12..16 -> t("Good afternoon", "नमस्ते")
            in 17..21 -> t("Good evening", "शुभ संध्या")
            else -> t("Namaste", "नमस्ते")
        }
    }

    private fun fillLatest() {
        latestBox.removeAllViews()
        val all = LabStore.all(activity)
        val shown = Catalog.checks.mapNotNull { ch -> all.lastOrNull { it.kind == ch.key }?.let { ch to it } }.sortedWith(Comparator { a, b -> b.second.at.compareTo(a.second.at) }).take(3)
        val symptom = HealthLog.symptoms(activity).lastOrNull()
        if (shown.isEmpty() && symptom == null) {
            val empty = W.text(activity, t("No results yet. Try a heart rate check: it takes 30 seconds.",
                "अभी कोई नतीजा नहीं। धड़कन की जाँच कीजिए: 30 सेकंड लगते हैं।"), 15f, Fx.SUB)
            empty.background = W.card(activity, 18)
            empty.setPadding(dp(16), dp(14), dp(16), dp(14))
            latestBox.addView(empty, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return
        }
        val fmt = SimpleDateFormat("d MMM, h:mm a", Locale("en", "IN"))
        if (symptom != null) {
            val area = SymptomCheck.Area.values().firstOrNull { it.name == symptom.area }
            val level = SymptomCheck.Level.values().firstOrNull { it.name == symptom.level }
            if (area != null && level != null) latestBox.addView(row(t("Symptom check: ", "लक्षण जाँच: ") + SymptomCheck.areaName(area, hindi),
                fmt.format(Date(symptom.at)), W.chip(activity, W.levelStatus(level), SymptomCheck.levelTitle(level, hindi))) { actions.showTab(2) })
        }
        for ((ch, e) in shown) {
            val st = ch.band?.let { (lo, hi) -> if (e.value < lo || e.value > hi) W.Status.WATCH else W.Status.GOOD } ?: W.Status.INFO
            val label = when (st) {
                W.Status.GOOD -> t("Usual range", "सामान्य सीमा")
                W.Status.WATCH -> t("Outside usual range", "सामान्य सीमा से बाहर")
                else -> t("Your result", "आपका नतीजा")
            }
            latestBox.addView(row(t(ch.en, ch.hi) + ": " + e.text, fmt.format(Date(e.at)), W.chip(activity, st, label)) { actions.showTab(2) })
        }
    }

    private fun row(title: String, sub: String, chip: View, onClick: () -> Unit): View {
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.background = W.card(activity, 18)
        box.setPadding(dp(16), dp(12), dp(16), dp(12))
        box.addView(W.text(activity, title, 16f, Fx.INK, medium = true))
        val r = LinearLayout(activity)
        r.orientation = LinearLayout.HORIZONTAL
        r.setGravity(Gravity.CENTER_VERTICAL)
        r.addView(W.text(activity, sub, 13f, Fx.SUB), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(chip)
        box.addView(r, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(6)))
        Fx.pressable(box)
        box.setOnClickListener { onClick() }
        box.layoutParams = W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(8))
        return box
    }

    private fun fillToday() {
        todayBox.removeAllViews()
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.HORIZONTAL
        fun stat(big: String, small: String): View {
            val c = LinearLayout(activity)
            c.orientation = LinearLayout.VERTICAL
            c.background = W.card(activity, 18)
            c.setPadding(dp(16), dp(12), dp(16), dp(12))
            c.addView(W.text(activity, big, 22f, Fx.NAVY, medium = true))
            c.addView(W.text(activity, small, 13f, Fx.SUB))
            return c
        }
        val steps = FitnessStore.steps(activity)
        box.addView(stat(steps?.toString() ?: "–", t("steps today", "आज के क़दम")), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
        val dayStart = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
        val workouts = FitnessStore.all(activity).count { it.timeMillis >= dayStart }
        box.addView(stat(workouts.toString(), t("workouts logged", "कसरत दर्ज")), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
        val meds = HealthLog.reminders(activity).map { it.medicine.lowercase() }.distinct().size
        box.addView(stat(meds.toString(), t("medicine reminders", "दवा रिमाइंडर")), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        todayBox.addView(box)
    }

    override fun refresh() {
        if (!built) build()
        status.text = when {
            EngineHolder.loadPercent >= 0 -> t("Assistant getting ready (${EngineHolder.loadPercent}%) · checks work now",
                "सहायक तैयार हो रही है (${EngineHolder.loadPercent}%) · जाँचें अभी चलती हैं")
            EngineHolder.engine != null -> t("Ready · works offline", "तैयार · बिना इंटरनेट")
            else -> t("Checks ready · add a model in Settings for the assistant", "जाँचें तैयार · सहायक के लिए सेटिंग में मॉडल जोड़ें")
        }
        fillLatest()
        fillToday()
    }

    /** Rebuild everything (after the language changes). */
    fun rebuild() { built = false; refresh() }
}
