package com.sahayak.health.ui

import android.app.Activity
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
import com.sahayak.health.core.ActivityQuestion
import com.sahayak.health.core.Lang
import com.sahayak.health.core.Mobility
import com.sahayak.health.core.SymptomCheck
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The health record: every check over time (with the usual range behind the line), symptom
 * checks, medicine reminders and activity. A summary can be copied for a doctor.
 */
class TrackScreen(private val activity: Activity, private val runCheck: (com.sahayak.health.core.LabIntent.Kind) -> Unit) : Screen {
    override val view = FrameLayout(activity)
    private val col = LinearLayout(activity)

    private fun dp(v: Int) = Ui.dp(activity, v)
    private val hindi get() = AppPrefs.hindiUi(activity)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)
    private val fmt = SimpleDateFormat("d MMM, h:mm a", Locale("en", "IN"))

    init {
        view.setBackgroundColor(Fx.CANVAS)
        val scroll = ScrollView(activity)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18), dp(14), dp(18), dp(28))
        scroll.addView(col)
        scroll.isVerticalScrollBarEnabled = false
        view.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    override fun refresh() {
        col.removeAllViews()
        col.addView(W.text(activity, t("Your health record", "आपका स्वास्थ्य रिकॉर्ड"), 26f, Fx.NAVY, medium = true))
        col.addView(W.text(activity, t("Kept only on this phone. Show it to your doctor, or copy a summary.",
            "सिर्फ़ इसी फ़ोन में। डॉक्टर को दिखाएँ या सारांश कॉपी करें।"), 14f, Fx.SUB).apply { setPadding(0, dp(4), 0, 0) })
        col.addView(W.pill(activity, t("Copy a summary for my doctor", "डॉक्टर के लिए सारांश कॉपी करें"), false) {
            Ui.copy(activity, "Healix summary", summary())
        }, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(14)))

        // --- readings ------------------------------------------------------------------
        col.addView(W.section(activity, t("Phone checks", "फ़ोन से जाँच")))
        val all = LabStore.all(activity)
        var any = false
        for (ch in Catalog.checks) {
            val list = all.filter { it.kind == ch.key }
            if (list.isEmpty()) continue
            any = true
            val last = list.last()
            val card = LinearLayout(activity)
            card.orientation = LinearLayout.VERTICAL
            card.background = W.card(activity, 20)
            card.setPadding(dp(16), dp(14), dp(16), dp(12))
            val head = LinearLayout(activity)
            head.orientation = LinearLayout.HORIZONTAL
            head.setGravity(Gravity.CENTER_VERTICAL)
            head.addView(Icons.box(activity, ch.icon, Fx.INDIGO, 20, 36, Ui.rounded(Fx.INFO_BG, 18, activity)), LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })
            head.addView(W.text(activity, t(ch.en, ch.hi), 16f, Fx.INK, medium = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val again = W.text(activity, t("Check", "जाँचें"), 14f, Fx.INDIGO, medium = true)
            again.setPadding(dp(10), dp(4), 0, dp(4))
            again.setOnClickListener { runCheck(ch.kind) }
            head.addView(again)
            card.addView(head)
            card.addView(W.text(activity, last.text + "  ·  " + fmt.format(Date(last.at)), 22f, Fx.NAVY).apply { setPadding(0, dp(6), 0, 0) })
            if (ch.unitEn.isNotEmpty()) card.addView(W.text(activity, t(ch.unitEn, ch.unitHi), 13f, Fx.SUB))
            val prev = if (list.size >= 2) list[list.size - 2].value else null
            Mobility.compare(last.value, prev, ch.lowerIsBetter, hindi)?.let { card.addView(W.text(activity, it, 14f, Fx.INK).apply { setPadding(0, dp(6), 0, 0) }) }
            if (list.size >= 2) {
                val tv = TrendView(activity)
                tv.points = list.map { it.at to it.value }
                tv.band = ch.band
                card.addView(tv, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(96), dp(8)))
                if (ch.band != null) card.addView(W.text(activity, t("Green band: the usual range. ▲ = outside it.", "हरी पट्टी: सामान्य सीमा। ▲ = उससे बाहर।"), 12f, Fx.SUB))
            }
            col.addView(card, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(10)))
        }
        if (!any) col.addView(empty(t("No checks yet. Open the Checks tab to start one.", "अभी कोई जाँच नहीं। जाँच शुरू करने के लिए जाँच टैब खोलें।")))

        // --- symptom checks -------------------------------------------------------------------
        col.addView(W.section(activity, t("Symptom checks", "लक्षण जाँच")))
        val sym = HealthLog.symptoms(activity).takeLast(10).reversed()
        if (sym.isEmpty()) col.addView(empty(t("None yet.", "अभी कोई नहीं।")))
        for (s in sym) {
            val area = SymptomCheck.Area.values().firstOrNull { it.name == s.area } ?: continue
            val level = SymptomCheck.Level.values().firstOrNull { it.name == s.level } ?: continue
            val card = LinearLayout(activity)
            card.orientation = LinearLayout.VERTICAL
            card.background = W.card(activity, 18)
            card.setPadding(dp(16), dp(12), dp(16), dp(12))
            card.addView(W.text(activity, SymptomCheck.areaName(area, hindi) + "  ·  " + fmt.format(Date(s.at)), 15f, Fx.INK, medium = true))
            card.addView(W.chip(activity, W.levelStatus(level), SymptomCheck.levelTitle(level, hindi)),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
            val note = W.text(activity, s.note, 13.5f, Fx.SUB)
            note.visibility = View.GONE
            note.setPadding(0, dp(6), 0, 0)
            card.addView(note)
            card.setOnClickListener { note.visibility = if (note.visibility == View.GONE) View.VISIBLE else View.GONE }
            col.addView(card, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(8)))
        }

        // --- medicines and activity --------------------------------------------------------------
        col.addView(W.section(activity, t("Medicine reminders", "दवा रिमाइंडर")))
        val meds = HealthLog.reminders(activity).groupBy { it.medicine.lowercase() + it.time }.values.map { it.last() }
        if (meds.isEmpty()) col.addView(empty(t("None yet. Say \"remind me to take my BP medicine at 9 PM\" in Ask.",
            "अभी कोई नहीं। पूछें टैब में कहें \"रात 9 बजे बीपी की दवा याद दिलाना\"।")))
        for (m in meds) col.addView(empty("${m.medicine} · ${m.time}" + if (m.daily) t(" · every day", " · रोज़") else ""))

        col.addView(W.section(activity, t("Activity this week", "इस हफ़्ते की गतिविधि")))
        col.addView(empty(FitnessStore.summary(activity, ActivityQuestion.Period.WEEK, hindi)))
    }

    private fun empty(s: String): View {
        val v = W.text(activity, s, 15f, Fx.INK)
        v.background = W.card(activity, 18)
        v.setPadding(dp(16), dp(12), dp(16), dp(12))
        v.layoutParams = W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(8))
        return v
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
