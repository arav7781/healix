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
import com.sahayak.health.core.Lang
import com.sahayak.health.core.SymptomCheck

/**
 * The first-run walkthrough: what Healix does, how the symptom check works, how to take
 * each phone check well, where the record lives, what Healix can't do, and two choices
 * (language and age group). It can be opened again from Settings.
 */
class Onboarding(private val activity: Activity, private val done: (tryHeartRate: Boolean) -> Unit) {
    val view = FrameLayout(activity)
    private val content = FrameLayout(activity)
    private val dots = LinearLayout(activity)
    private val next = TextView(activity)
    private val skip = TextView(activity)
    private var page = 0
    private val pages = 5

    private fun dp(v: Int) = Ui.dp(activity, v)
    private val hindi get() = AppPrefs.hindiUi(activity)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)

    init {
        view.setBackgroundColor(Fx.CANVAS)
        view.isClickable = true
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        val top = LinearLayout(activity)
        top.setGravity(Gravity.END)
        skip.textSize = 15f
        skip.setTextColor(Fx.SUB)
        skip.setPadding(dp(16), dp(14), dp(18), dp(8))
        skip.setOnClickListener { finish(false) }
        top.addView(skip)
        col.addView(top)
        col.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val bottom = LinearLayout(activity)
        bottom.orientation = LinearLayout.HORIZONTAL
        bottom.setGravity(Gravity.CENTER_VERTICAL)
        bottom.setPadding(dp(22), dp(10), dp(18), dp(22))
        dots.orientation = LinearLayout.HORIZONTAL
        bottom.addView(dots, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        next.textSize = 16f
        next.setTextColor(Color.WHITE)
        next.gravity = Gravity.CENTER
        next.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        next.background = Ui.rounded(Fx.INDIGO, 25, activity)
        next.setPadding(dp(26), 0, dp(26), 0)
        Fx.pressable(next)
        next.setOnClickListener { if (page < pages - 1) show(page + 1) else finish(false) }
        bottom.addView(next, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(50)))
        col.addView(bottom)
        view.addView(col)
        show(0)
    }

    private fun finish(tryHeart: Boolean) {
        AppPrefs.setOnboarded(activity)
        view.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(240).withEndAction {
            view.visibility = View.GONE; view.alpha = 1f; view.translationY = 0f
            done(tryHeart)
        }.start()
    }

    fun restart() { view.visibility = View.VISIBLE; show(0) }

    private fun show(i: Int) {
        val forward = i >= page
        page = i
        skip.text = t("Skip", "छोड़ें")
        skip.visibility = if (i == pages - 1) View.INVISIBLE else View.VISIBLE
        next.text = if (i == pages - 1) t("Go to Healix", "हीलिक्स खोलें") else t("Next", "आगे")
        dots.removeAllViews()
        for (k in 0 until pages) {
            val d = View(activity)
            d.background = Ui.rounded(if (k == i) Fx.INDIGO else 0xFFCBD7E4.toInt(), 4, activity)
            dots.addView(d, LinearLayout.LayoutParams(if (k == i) dp(22) else dp(8), dp(8)).apply { marginEnd = dp(6) })
        }
        content.removeAllViews()
        val scroll = ScrollView(activity)
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(24), dp(4), dp(24), dp(16))
        scroll.addView(col)
        when (i) {
            0 -> welcome(col)
            1 -> symptoms(col)
            2 -> checks(col)
            3 -> record(col)
            else -> setup(col)
        }
        content.addView(scroll)
        scroll.alpha = 0f
        scroll.translationX = (if (forward) dp(40) else -dp(40)).toFloat()
        scroll.animate().alpha(1f).translationX(0f).setInterpolator(Fx.spring(0.7f)).setDuration(420).start()
    }

    private fun title(col: LinearLayout, s: String, sub: String) {
        col.addView(W.text(activity, s, 28f, Fx.NAVY, medium = true).apply { setPadding(0, dp(18), 0, 0); letterSpacing = -0.01f })
        col.addView(W.text(activity, sub, 16f, Fx.SUB).apply { setPadding(0, dp(8), 0, dp(10)) })
    }

    private fun point(col: LinearLayout, icon: Ic, head: String, body: String) {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.background = W.card(activity, 18)
        row.setPadding(dp(14), dp(12), dp(14), dp(12))
        row.addView(Icons.box(activity, icon, Fx.INDIGO, 22, 40, Ui.rounded(Fx.INFO_BG, 20, activity)), LinearLayout.LayoutParams(dp(40), dp(40)))
        val c = LinearLayout(activity)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(12), 0, 0, 0)
        c.addView(W.text(activity, head, 16f, Fx.INK, medium = true))
        c.addView(W.text(activity, body, 14f, Fx.SUB).apply { setPadding(0, dp(2), 0, 0) })
        row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(row, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(10)))
        Fx.enter(row, 80L * col.childCount)
    }

    private fun welcome(col: LinearLayout) {
        val logo = ImageView(activity)
        logo.setImageResource(activity.resources.getIdentifier("healix_logo", "drawable", activity.packageName))
        logo.adjustViewBounds = true
        col.addView(logo, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(150), dp(10)))
        title(col, t("Your health companion, right on your phone", "आपका स्वास्थ्य साथी, आपके फ़ोन में"),
            t("Healix works without internet. Here's what it does, in four short pages.", "हीलिक्स बिना इंटरनेट चलती है। चार छोटे पन्नों में जानिए यह क्या करती है।"))
        point(col, Ic.CROSS, t("Check a symptom", "लक्षण जाँचें"), t("A few questions, then how soon to see a doctor and what to do now.", "कुछ सवाल, फिर डॉक्टर को कितनी जल्दी दिखाएँ और अभी क्या करें।"))
        point(col, Ic.HEART, t("Health checks with your phone", "फ़ोन से स्वास्थ्य जाँच"), t("Heart rate, breathing, walking, balance and more, using the camera, motion sensor and screen.", "धड़कन, साँस, चलना, संतुलन और भी, कैमरा, मोशन सेंसर और स्क्रीन से।"))
        point(col, Ic.CHART, t("Your health record", "आपका स्वास्थ्य रिकॉर्ड"), t("Every result over time, ready to show your doctor.", "हर नतीजा समय के साथ, डॉक्टर को दिखाने के लिए तैयार।"))
        point(col, Ic.CHAT, t("Ask anything about health", "सेहत के बारे में कुछ भी पूछें"), t("In Hindi, English or Hinglish, by voice or typing; medicine reminders too.", "हिंदी, अंग्रेज़ी या हिंग्लिश में, बोलकर या लिखकर; दवा के रिमाइंडर भी।"))
    }

    private fun symptoms(col: LinearLayout) {
        title(col, t("How the symptom check works", "लक्षण जाँच कैसे काम करती है"),
            t("Tell Healix what's wrong. It asks about warning signs, how long, how bad, and who it's for. Then it gives one of four answers:",
                "हीलिक्स को बताइए क्या तकलीफ़ है। यह चेतावनी के लक्षण, कब से, कितनी और किसके लिए पूछती है। फिर चार में से एक जवाब देती है:"))
        for (l in SymptomCheck.Level.values()) {
            col.addView(W.chip(activity, W.levelStatus(l), SymptomCheck.levelTitle(l, hindi)).apply { textSize = 15f },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        }
        col.addView(W.text(activity, t("You also get what to do now, signs to watch for, and a short note for your doctor. " +
            "Healix doesn't name diseases or suggest medicines: a doctor decides that.",
            "साथ में अभी क्या करें, किन लक्षणों पर नज़र रखें, और डॉक्टर के लिए छोटा नोट मिलता है। हीलिक्स बीमारी का नाम या दवा नहीं बताती: यह डॉक्टर तय करते हैं।"), 15f, Fx.INK)
            .apply { setPadding(0, dp(18), 0, 0) })
    }

    private fun checks(col: LinearLayout) {
        title(col, t("Health checks with your phone", "फ़ोन से स्वास्थ्य जाँच"),
            t("For good readings: rest a minute first, sit or stand still, and follow the steps on screen. Each check shows its own steps before it starts.",
                "अच्छी रीडिंग के लिए: पहले एक मिनट आराम करें, स्थिर बैठें या खड़े हों, और स्क्रीन के क़दम मानें। हर जाँच शुरू से पहले अपने क़दम दिखाती है।"))
        for (ch in Catalog.checks) point(col, ch.icon, t(ch.en, ch.hi), t(ch.howEn, ch.howHi) + "  ·  " + t(ch.sensorEn, ch.sensorHi))
        col.addView(W.text(activity, t("These are wellness checks, not medical tests. They help you notice changes and talk to your doctor.",
            "ये सेहत की जाँचें हैं, मेडिकल टेस्ट नहीं। ये बदलाव पहचानने और डॉक्टर से बात करने में मदद करती हैं।"), 14f, Fx.SUB)
            .apply { setPadding(0, dp(14), 0, 0) })
    }

    private fun record(col: LinearLayout) {
        title(col, t("Your record, and staying safe", "आपका रिकॉर्ड, और सुरक्षा"),
            t("Results stay on this phone; nothing is sent anywhere.", "नतीजे इसी फ़ोन में रहते हैं; कुछ भी कहीं नहीं भेजा जाता।"))
        point(col, Ic.CHART, t("The Record tab", "रिकॉर्ड टैब"), t("Each check over time, with the usual range shaded. Copy a summary for your doctor.", "हर जाँच समय के साथ, सामान्य सीमा के साथ। डॉक्टर के लिए सारांश कॉपी करें।"))
        point(col, Ic.PHONE, t("SOS, always at the top", "SOS, हमेशा ऊपर"), t("Opens 112 (emergency) and Tele-MANAS 14416 (mental health). You press call.", "112 (इमरजेंसी) और टेली-मानस 14416 (मानसिक स्वास्थ्य) खोलता है। कॉल आप दबाते हैं।"))
        point(col, Ic.SHIELD, t("What Healix can't do", "हीलिक्स क्या नहीं कर सकती"), t("It isn't a doctor or a medical device. It doesn't diagnose, prescribe or change medicines.", "यह डॉक्टर या मेडिकल डिवाइस नहीं है। यह बीमारी नहीं बताती, दवा नहीं लिखती या बदलती।"))
    }

    private fun setup(col: LinearLayout) {
        title(col, t("Two quick choices", "दो छोटे चुनाव"), t("You can change them later in Settings.", "बाद में सेटिंग में बदल सकते हैं।"))
        col.addView(W.text(activity, t("Language for the screens", "स्क्रीन की भाषा"), 16f, Fx.INK, medium = true).apply { setPadding(0, dp(8), 0, 0) })
        val (_, lang) = Column.page(activity)
        lang.target.setPadding(0, 0, 0, 0)
        val langCol = Column(activity, col)
        langCol.choices(listOf("English" to false, "हिंदी" to true), AppPrefs.hindiUi(activity)) { v -> AppPrefs.setHindiUi(activity, v); show(page) }
        col.addView(W.text(activity, t("Your age group (for typical ranges and the symptom check)", "आपकी उम्र (सामान्य सीमा और लक्षण जाँच के लिए)"), 16f, Fx.INK, medium = true)
            .apply { setPadding(0, dp(18), 0, 0) })
        val ages = listOf(t("18 to 59", "18 से 59") to "ADULT", t("60 or older", "60 या ज़्यादा") to "OLDER", t("Skip", "छोड़ें") to "")
        langCol.choices(ages, AppPrefs.ageGroup(activity)) { v -> AppPrefs.setAgeGroup(activity, v) }
        col.addView(W.pill(activity, t("Try a heart rate check now", "अभी धड़कन की जाँच करें"), true) { finish(true) },
            W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(26)))
    }
}
