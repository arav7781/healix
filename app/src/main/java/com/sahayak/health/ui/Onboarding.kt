package com.sahayak.health.ui

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.sahayak.health.app.AppPrefs
import com.sahayak.health.core.Lang
import com.sahayak.health.core.SymptomCheck

/**
 * The first-run walkthrough from Arav's design: Welcome (page 1), how the symptom check
 * answers (2), the six phone checks (3), the record and safety (4), and language and age
 * (5). It can be opened again from Settings.
 */
class Onboarding(private val activity: Activity, private val done: (tryHeartRate: Boolean) -> Unit) {
    val view = FrameLayout(activity)
    private var page = 0
    private val pages = 5

    private fun dp(v: Int) = Ui.dp(activity, v)
    private val hindi get() = AppPrefs.hindiUi(activity)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)

    init {
        view.setBackgroundColor(Color.WHITE)
        view.isClickable = true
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

    /** Back on the phone: one page back, or nothing on the first page. */
    fun back(): Boolean { if (page > 0) { show(page - 1); return true }; return false }

    private fun show(i: Int) {
        val forward = i >= page
        page = i
        view.removeAllViews()
        val col = K.column(activity)
        col.setPadding(dp(24), dp(16), dp(24), dp(24))

        // Top row: "1 of 5" and Skip, or a back arrow on later pages.
        val top = K.row(activity)
        if (i > 0) {
            val back = K.iconButton(activity, Ic.BACK, t("Back", "पीछे"), Fx.INK) { show(page - 1) }
            (back.layoutParams as LinearLayout.LayoutParams).marginStart = -dp(10)
            top.addView(back)
        }
        top.addView(K.text(activity, t("${i + 1} of $pages", "$pages में से ${i + 1}"), 13f, Fx.SUB, bold = true),
            K.weight().apply { if (i > 0) marginStart = dp(6) })
        if (i < pages - 1) top.addView(K.link(activity, t("Skip", "छोड़ें")) { show(pages - 1) })
        col.addView(top, K.lp(h = dp(44)))

        val scroll = ScrollView(activity)
        scroll.isVerticalScrollBarEnabled = false
        val body = K.column(activity)
        scroll.addView(body)
        when (i) {
            0 -> welcome(body)
            1 -> symptoms(body)
            2 -> checks(body)
            3 -> record(body)
            else -> setup(body)
        }
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bottom: dots, then the buttons.
        col.addView(K.dots(activity, pages, i), K.lp(top = dp(16)))
        if (i < pages - 1) {
            col.addView(K.primary(activity, t("Next", "आगे")) { show(page + 1) }, K.lp(h = dp(56), top = dp(20)))
        } else {
            col.addView(K.primary(activity, t("Try a heart rate check now", "अभी धड़कन की जाँच करें"), Ic.HEART_PULSE) { finish(true) }, K.lp(h = dp(56), top = dp(18)))
            col.addView(K.secondary(activity, t("Go to Healix", "हीलिक्स खोलें")) { finish(false) }, K.lp(h = dp(56), top = dp(12)))
            col.addView(K.text(activity, t("You can change these any time in Settings.", "इन्हें कभी भी सेटिंग में बदल सकते हैं।"), 12f, Fx.SUB)
                .apply { gravity = Gravity.CENTER }, K.lp(top = dp(10)))
        }
        view.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        scroll.alpha = 0f
        scroll.translationX = (if (forward) dp(40) else -dp(40)).toFloat()
        scroll.animate().alpha(1f).translationX(0f).setInterpolator(Fx.spring(0.7f)).setDuration(420).start()
    }

    private fun title(col: LinearLayout, s: String, sub: String) {
        col.addView(K.heading(activity, s, 26f), K.lp(top = dp(14)))
        col.addView(K.text(activity, sub, 15f, Fx.SUB), K.lp(top = dp(8)))
    }

    /** A soft grey row with a white icon tile, as on the Welcome page. */
    private fun point(col: LinearLayout, icon: Ic, color: Int, head: String, body: String? = null, tileBg: Int = Color.WHITE, rowBg: Int = Fx.CANVAS) {
        val row = K.row(activity, if (body == null) Gravity.CENTER_VERTICAL else Gravity.TOP)
        row.background = Ui.rounded(rowBg, 16, activity)
        row.setPadding(dp(14), dp(12), dp(14), dp(12))
        row.addView(K.tile(activity, icon, color, tileBg, 36, 20, 10))
        val c = K.column(activity)
        c.setPadding(dp(12), 0, 0, 0)
        c.addView(K.text(activity, head, 15f, Fx.INK, bold = true))
        if (body != null) c.addView(K.text(activity, body, 13.5f, Fx.SUB), K.lp(top = dp(2)))
        if (body == null) c.setGravity(Gravity.CENTER_VERTICAL)
        row.addView(c, K.weight())
        col.addView(row, K.lp(top = dp(10)))
        Fx.enter(row, 70L * col.childCount)
    }

    private fun welcome(col: LinearLayout) {
        // The logo in three soft circles.
        val outer = FrameLayout(activity)
        outer.background = android.graphics.drawable.GradientDrawable().apply { setShape(android.graphics.drawable.GradientDrawable.OVAL); setColor(0xFFF3F8FE.toInt()) }
        val mid = FrameLayout(activity)
        mid.background = android.graphics.drawable.GradientDrawable().apply { setShape(android.graphics.drawable.GradientDrawable.OVAL); setColor(0xFFE6F1FD.toInt()) }
        val inner = FrameLayout(activity)
        inner.background = Ui.rounded(Color.WHITE, 32, activity, 0xFFDCE7F5.toInt())
        val logo = K.logo(activity, 76)
        logo.contentDescription = "Healix"
        inner.addView(logo, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.CENTER))
        mid.addView(inner, FrameLayout.LayoutParams(dp(112), dp(112), Gravity.CENTER))
        outer.addView(mid, FrameLayout.LayoutParams(dp(160), dp(160), Gravity.CENTER))
        val holder = FrameLayout(activity)
        holder.addView(outer, FrameLayout.LayoutParams(dp(212), dp(212), Gravity.CENTER))
        col.addView(holder, K.lp(h = dp(212), top = dp(14)))
        outer.scaleX = 0.9f; outer.scaleY = 0.9f; outer.alpha = 0f
        outer.animate().scaleX(1f).scaleY(1f).alpha(1f).setInterpolator(Fx.spring(1.2f)).setDuration(600).start()

        val eyebrow = K.eyebrow(activity, t("Your health. Our care.", "आपकी सेहत। हमारी देखभाल।"), Fx.TEAL)
        eyebrow.gravity = Gravity.CENTER
        col.addView(eyebrow, K.lp(top = dp(20)))
        val h = K.heading(activity, t("Welcome to Healix", "हीलिक्स में आपका स्वागत है"), 28f)
        h.gravity = Gravity.CENTER
        col.addView(h, K.lp(top = dp(10)))
        val p = K.text(activity, t("A health helper on your phone. Check how you feel, do quick checks and keep a record for your doctor.",
            "आपके फ़ोन में सेहत का साथी। कैसा महसूस कर रहे हैं जाँचें, जल्दी जाँचें करें और डॉक्टर के लिए रिकॉर्ड रखें।"), 16f, Fx.SUB)
        p.gravity = Gravity.CENTER
        col.addView(p, K.lp(top = dp(10)).apply { marginStart = dp(8); marginEnd = dp(8) })
        val list = K.column(activity)
        point(list, Ic.STETHO, Fx.INDIGO, t("Check a symptom, step by step", "लक्षण जाँचें, क़दम दर क़दम"))
        point(list, Ic.HEART, Fx.RED, t("Six checks using just your phone", "सिर्फ़ फ़ोन से छह जाँचें"))
        point(list, Ic.FILE, Fx.TEAL, t("A record you can share with your doctor", "डॉक्टर को दिखाने लायक़ रिकॉर्ड"))
        col.addView(list, K.lp(top = dp(16)))
    }

    private fun symptoms(col: LinearLayout) {
        title(col, t("How the symptom check works", "लक्षण जाँच कैसे काम करती है"),
            t("Tell Healix what's wrong. It asks about warning signs, how long and how bad. Then it tells you one of these:",
                "हीलिक्स को बताइए क्या तकलीफ़ है। यह चेतावनी के लक्षण, कब से और कितनी, पूछती है। फिर इनमें से एक बताती है:"))
        for (l in listOf(SymptomCheck.Level.SELF_CARE, SymptomCheck.Level.DOCTOR_SOON, SymptomCheck.Level.DOCTOR_TODAY, SymptomCheck.Level.EMERGENCY)) {
            val lk = K.look(l, hindi)
            val row = K.row(activity)
            row.background = Ui.rounded(lk.bg, 16, activity, lk.line)
            row.setPadding(dp(14), dp(12), dp(14), dp(12))
            row.addView(K.Shape(activity, l), LinearLayout.LayoutParams(dp(22), dp(22)))
            val w = K.column(activity)
            w.setPadding(dp(12), 0, 0, 0)
            w.addView(K.text(activity, lk.label, 15f, lk.titleColor, bold = true))
            w.addView(K.text(activity, when (l) {
                SymptomCheck.Level.SELF_CARE -> t("Rest and simple care at home.", "घर पर आराम और देखभाल।")
                SymptomCheck.Level.DOCTOR_SOON -> t("Book a visit in the next 1 to 2 days.", "अगले 1 से 2 दिन में डॉक्टर को दिखाएँ।")
                SymptomCheck.Level.DOCTOR_TODAY -> t("Get seen today.", "आज ही दिखाएँ।")
                SymptomCheck.Level.EMERGENCY -> t("Call 112 or go to hospital now.", "अभी 112 पर फ़ोन करें या अस्पताल जाएँ।")
            }, 13.5f, lk.bodyColor), K.lp(top = dp(2)))
            row.addView(w, K.weight())
            col.addView(row, K.lp(top = dp(10)))
            Fx.enter(row, 70L * col.childCount)
        }
        col.addView(K.text(activity, t("You also get what to do now, signs to watch for and a note for your doctor. Healix doesn't name diseases or suggest medicines: a doctor decides that.",
            "साथ में अभी क्या करें, किन लक्षणों पर नज़र रखें और डॉक्टर के लिए नोट मिलता है। हीलिक्स बीमारी का नाम या दवा नहीं बताती: यह डॉक्टर तय करते हैं।"), 14f, Fx.SUB), K.lp(top = dp(16)))
    }

    private fun checks(col: LinearLayout) {
        title(col, t("Six checks with just your phone", "सिर्फ़ फ़ोन से छह जाँचें"),
            t("Each takes under a minute. Rest first, keep still, and follow the steps on screen.", "हर जाँच एक मिनट से कम लेती है। पहले आराम करें, स्थिर रहें और स्क्रीन के क़दम मानें।"))
        val how = mapOf(
            "pulse_finger" to t("Fingertip on the back camera · 30 s", "पीछे के कैमरा पर उँगली · 30 सेकंड"),
            "walk_test" to t("Chair, a 3 m mark, phone in pocket", "कुर्सी, 3 मीटर का निशान, फ़ोन जेब में"),
            "balance" to t("Feet together, phone to chest · 20 s", "पैर साथ, फ़ोन छाती पर · 20 सेकंड"),
            "steadiness" to t("Phone flat at arm's length · 15 s", "फ़ोन सीधा, हाथ आगे · 15 सेकंड"),
            "tapping" to t("Right hand, then left · 10 s each", "दायाँ हाथ, फिर बायाँ · 10-10 सेकंड"),
            "reaction" to t("Tap when the circle turns green · 5 times", "गोला हरा हो तो टैप करें · 5 बार"))
        for ((key, line) in how) {
            val ch = Catalog.byKey(key) ?: continue
            val (fg, bg) = K.tint(key)
            point(col, if (key == "pulse_finger") Ic.HEART_PULSE else ch.icon, fg, t(ch.en, ch.hi), line, bg, Color.WHITE)
            (col.getChildAt(col.childCount - 1).background as? android.graphics.drawable.GradientDrawable)?.setStroke(dp(1), Fx.GLASS_LINE)
        }
        col.addView(K.text(activity, t("For walking and balance, have someone nearby and stay next to a wall or chair. These are wellness checks, not medical tests.",
            "चलने और संतुलन के लिए पास में कोई रहे और दीवार या कुर्सी के पास रहें। ये सेहत की जाँचें हैं, मेडिकल टेस्ट नहीं।"), 14f, Fx.SUB), K.lp(top = dp(14)))
    }

    private fun record(col: LinearLayout) {
        title(col, t("Your record, and staying safe", "आपका रिकॉर्ड, और सुरक्षा"),
            t("Results stay on this phone. Nothing is sent anywhere.", "नतीजे इसी फ़ोन में रहते हैं। कुछ भी कहीं नहीं भेजा जाता।"))
        point(col, Ic.CLIPBOARD, Fx.INDIGO, t("My record", "मेरा रिकॉर्ड"), t("Each check over time, your symptom checks and medicines. Copy a summary for your doctor.", "हर जाँच समय के साथ, लक्षण जाँचें और दवाएँ। डॉक्टर के लिए सारांश कॉपी करें।"))
        point(col, Ic.PHONE, Fx.RED, t("SOS, always at the top", "SOS, हमेशा ऊपर"), t("Opens 112 for emergencies and Tele-MANAS 14416 for mental health. You press call.", "इमरजेंसी के लिए 112 और मानसिक स्वास्थ्य के लिए टेली-मानस 14416 खोलता है। कॉल आप दबाते हैं।"))
        point(col, Ic.SHIELD, Fx.TEAL, t("What Healix can't do", "हीलिक्स क्या नहीं कर सकती"), t("It isn't a doctor or a medical device. It doesn't diagnose, prescribe or change medicines.", "यह डॉक्टर या मेडिकल डिवाइस नहीं है। यह बीमारी नहीं बताती, दवा नहीं लिखती या बदलती।"))
        point(col, Ic.LOCK, Fx.INDIGO, t("Works offline", "बिना इंटरनेट"), t("The assistant runs on your phone. It has no internet permission at all.", "सहायक आपके फ़ोन पर चलती है। इसके पास इंटरनेट की अनुमति ही नहीं है।"))
    }

    private fun setup(col: LinearLayout) {
        title(col, t("Let's set up Healix for you", "आइए हीलिक्स को आपके लिए तैयार करें"),
            t("This helps Healix speak your language and give advice that fits your age.", "इससे हीलिक्स आपकी भाषा बोलेगी और आपकी उम्र के हिसाब से सलाह देगी।"))

        col.addView(K.text(activity, "Language · भाषा", 14f, Fx.INK, bold = true), K.lp(top = dp(26)))
        val langs = K.row(activity)
        fun langCard(big: String, name: String, hi: Boolean): View {
            val on = AppPrefs.hindiUi(activity) == hi
            val c = K.column(activity)
            c.setGravity(Gravity.CENTER)
            c.background = Ui.rounded(if (on) Fx.INFO_BG else Color.WHITE, 18, activity, if (on) Fx.INDIGO else Fx.FIELD)
            if (on) (c.background as android.graphics.drawable.GradientDrawable).setStroke(dp(2), Fx.INDIGO)
            c.addView(K.heading(activity, big, 22f).apply { gravity = Gravity.CENTER })
            c.addView(K.text(activity, name, 15f, Fx.INK, bold = true).apply { gravity = Gravity.CENTER }, K.lp(top = dp(4)))
            c.contentDescription = name + if (on) ", selected" else ""
            Fx.pressable(c)
            c.setOnClickListener { AppPrefs.setHindiUi(activity, hi); show(page) }
            return c
        }
        langs.addView(langCard("Aa", "English", false), K.weight(h = dp(96)))
        langs.addView(langCard("अ", "हिंदी", true), K.weight(h = dp(96), start = dp(12)))
        col.addView(langs, K.lp(top = dp(12)))

        col.addView(K.text(activity, t("Your age group", "आपकी उम्र"), 14f, Fx.INK, bold = true), K.lp(top = dp(24)))
        val bands = listOf("18-39" to "18–39", "40-59" to "40–59", "60-74" to "60–74", "75+" to t("75 and over", "75 या ज़्यादा"))
        var r: LinearLayout? = null
        bands.forEachIndexed { i, (key, label) ->
            if (i % 2 == 0) { r = K.row(activity); col.addView(r, K.lp(top = if (i == 0) dp(12) else dp(10))) }
            val on = AppPrefs.ageBand(activity) == key
            val b = K.text(activity, label, 15f, Fx.INK, bold = true)
            b.gravity = Gravity.CENTER
            b.background = Ui.rounded(if (on) Fx.INFO_BG else Color.WHITE, 14, activity, Fx.FIELD)
            if (on) (b.background as android.graphics.drawable.GradientDrawable).setStroke(dp(2), Fx.INDIGO)
            b.contentDescription = label + if (on) ", selected" else ""
            Fx.pressable(b)
            b.setOnClickListener {
                AppPrefs.setAgeBand(activity, key)
                AppPrefs.setAgeGroup(activity, if (key == "60-74" || key == "75+") "OLDER" else "ADULT")
                show(page)
            }
            r!!.addView(b, K.weight(h = dp(52), start = if (i % 2 == 1) dp(10) else 0))
        }
    }
}
