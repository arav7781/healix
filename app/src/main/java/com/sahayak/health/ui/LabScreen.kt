package com.sahayak.health.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.sahayak.health.app.CameraPpg
import com.sahayak.health.app.LabStore
import com.sahayak.health.app.Motion
import com.sahayak.health.core.BreathAnalyzer
import com.sahayak.health.core.LabIntent
import com.sahayak.health.core.Mobility
import com.sahayak.health.core.PulseAnalyzer
import com.sahayak.health.core.Quality
import com.sahayak.health.core.Range01
import com.sahayak.health.core.StandCounter
import com.sahayak.health.core.VisionTest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Health checks with the phone's own sensors: camera and flash, front camera,
 * accelerometer and screen. They are wellness estimates, not medical tests, and the
 * screen says so everywhere a number appears. Results stay on the phone.
 */
class LabScreen(
    private val activity: Activity,
    private val onClose: () -> Unit,
    /** True while a check is reading the sensors, for the agents view. */
    private val onBusy: (Boolean, String) -> Unit,
    /** Hands a question about a result back to the assistant. */
    private val onAsk: (String) -> Unit,
    /** True: runs inside a card in the chat (no top bar, no page of its own). */
    private val inline: Boolean = false,
) {
    private val main = Handler(Looper.getMainLooper())
    val view = FrameLayout(activity)
    private val content = FrameLayout(activity)
    private val titleView = TextView(activity)
    private var stopRun: (() -> Unit)? = null
    private var pendingCamera: LabIntent.Kind? = null
    var hindi = false

    private fun dp(v: Int) = Ui.dp(activity, v)
    private fun t(en: String, hi: String) = if (hindi) hi else en

    private var onMenu = false
    private var headerBar: View? = null
    /** Right side of the page header (e.g. "Sound on" or "Try 2 of 5"). */
    private val headRight = LinearLayout(activity)
    private val backIcon by lazy { Icons.box(activity, Ic.BACK, Fx.INK, 22, 44) }

    init {
        if (inline) buildInline() else buildPage()
    }

    private fun buildInline() {
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.CENTER_VERTICAL)
        head.addView(Icons.box(activity, Ic.PULSE, Color.WHITE, 20, 36, W.brand(activity, 18)), LinearLayout.LayoutParams(dp(36), dp(36)))
        titleView.textSize = 17f
        titleView.setTextColor(0xFF0F1222.toInt())
        titleView.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        titleView.setPadding(dp(10), 0, 0, 0)
        head.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = Icons.box(activity, Ic.CLOSE, Fx.SUB, 18, 36)
        close.contentDescription = "Close the health check"
        close.setOnClickListener { stop(); onClose() }
        head.addView(close, LinearLayout.LayoutParams(dp(36), dp(36)))
        col.addView(head)
        col.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        view.addView(col)
    }

    private fun buildPage() {
        view.setBackgroundColor(Fx.CANVAS)
        view.isClickable = true
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setGravity(Gravity.CENTER_VERTICAL)
        bar.setPadding(dp(10), dp(14), dp(16), dp(4))
        backIcon.contentDescription = "Back"
        backIcon.setOnClickListener { back() }
        bar.addView(backIcon, LinearLayout.LayoutParams(dp(44), dp(44)))
        titleView.textSize = 17f
        titleView.setTextColor(Fx.INK)
        titleView.typeface = Type.heading(activity)
        titleView.setPadding(dp(6), 0, 0, 0)
        bar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(headRight)
        headerBar = bar
        col.addView(bar)
        col.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        view.addView(col)
    }

    // --- navigation ------------------------------------------------------------

    /** Opens the menu, or goes straight to one check's instructions. */
    fun open(kind: LabIntent.Kind) {
        if (kind == LabIntent.Kind.MENU) showMenu() else showIntro(kind)
    }

    /** Back: from a running check or its instructions to the menu, from the menu out. */
    fun back(): Boolean {
        if (stopRun != null) { stop(); showMenu(); return true }
        if (onMenu) { stop(); onClose(); return true }
        showMenu()
        return true
    }

    /** True while a check is reading the sensors. */
    val isRunning: Boolean get() = stopRun != null

    fun onPause() {
        if (stopRun != null) {
            stop()
            page(t("Check stopped", "जाँच रुक गई")) { c ->
                c.text(t("The check stopped because Healix went into the background. Sensors only read while you can see the screen.",
                    "Healix बंद होने से जाँच रुक गई। सेंसर तभी पढ़े जाते हैं जब स्क्रीन आपके सामने हो।"))
                c.button(t("Back to health checks", "जाँचों पर वापस")) { showMenu() }
            }
        }
    }

    fun stop() {
        val s = stopRun
        stopRun = null
        s?.invoke()
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onBusy(false, "")
    }


    /** Shows the page header with [title] and an empty right side. */
    private fun header(title: String) {
        if (!inline) { backIcon.visibility = View.VISIBLE; headerBar?.visibility = View.VISIBLE }
        headRight.removeAllViews()
        titleView.text = title
    }

    private fun page(title: String, build: (Column) -> Unit) {
        onMenu = false
        if (!inline) { backIcon.visibility = View.VISIBLE; headerBar?.visibility = View.VISIBLE }
        headRight.removeAllViews()
        titleView.text = title
        content.removeAllViews()
        val (scroll, c) = Column.page(activity)
        build(c)
        content.addView(scroll)
        scroll.alpha = 0f
        scroll.translationY = dp(16).toFloat()
        scroll.animate().alpha(1f).translationY(0f).setInterpolator(Ui.decelerate(2f)).setDuration(240).start()
    }

    private fun disclaimer(c: Column) {
        val box = c.card(color = 0xFFFFF1E0.toInt())
        box.text(t("Wellness estimates, not medical tests. They don't replace a lab test or a doctor, and they can't diagnose anything.",
            "ये सेहत के अंदाज़े हैं, मेडिकल टेस्ट नहीं। ये लैब टेस्ट या डॉक्टर की जगह नहीं लेते और कोई बीमारी नहीं बताते।"), 14f, color = 0xFF7A3E00.toInt())
    }

    // --- the menu ----------------------------------------------------------------

    private fun showMenu() {
        page("") { c ->
            c.add(K.heading(activity, t("Checks", "जाँचें"), 28f), 14)
            c.text(t("Quick checks using just your phone. Each one takes under a minute.", "सिर्फ़ फ़ोन से जल्दी जाँचें। हर जाँच एक मिनट से कम लेती है।"), 15f, color = Fx.SUB)
            val tip = K.row(activity, Gravity.TOP)
            tip.background = Ui.rounded(Fx.INFO_BG, 14, activity)
            tip.setPadding(dp(14), dp(12), dp(14), dp(12))
            tip.addView(IconView(activity, Ic.INFO, 0xFF0E3F86.toInt()), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10); topMargin = dp(1) })
            tip.addView(K.text(activity, t("For walking and balance, have someone nearby and stay next to a wall or chair.",
                "चलने और संतुलन के लिए पास में कोई रहे और दीवार या कुर्सी के पास रहें।"), 14f, 0xFF0E3F86.toInt()), K.weight())
            c.add(tip, 14)
            val main = listOf(
                LabIntent.Kind.FINGER_PULSE to t("Fingertip on the back camera · 30 s", "पीछे के कैमरा पर उँगली · 30 सेकंड"),
                LabIntent.Kind.WALK_TEST to t("Chair, a 3 m mark, phone in pocket", "कुर्सी, 3 मीटर का निशान, फ़ोन जेब में"),
                LabIntent.Kind.BALANCE to t("Feet together, phone to chest · 20 s", "पैर साथ, फ़ोन छाती पर · 20 सेकंड"),
                LabIntent.Kind.STEADINESS to t("Phone flat at arm's length · 15 s", "फ़ोन सीधा, हाथ आगे · 15 सेकंड"),
                LabIntent.Kind.TAPPING to t("Right hand, then left · 10 s each", "दायाँ हाथ, फिर बायाँ · 10-10 सेकंड"),
                LabIntent.Kind.REACTION to t("Tap when the circle turns green · 5 times", "गोला हरा हो तो टैप करें · 5 बार"))
            main.forEachIndexed { i, (k, how) -> Fx.enter(c.add(checkRow(k, how, isNew = k != LabIntent.Kind.FINGER_PULSE), 12), 60L + 45L * i) }
            c.add(K.heading(activity, t("More checks", "और जाँचें"), 18f), 22)
            for (k in listOf(LabIntent.Kind.BREATHING, LabIntent.Kind.SIT_TO_STAND, LabIntent.Kind.NEAR_VISION, LabIntent.Kind.FACE_PULSE)) {
                val ch = Catalog.byKind(k) ?: continue
                Fx.enter(c.add(checkRow(k, t(ch.howEn, ch.howHi), false), 12), 330L)
            }
            disclaimer(c)
            val road = c.card(t("Researched, not offered yet", "शोध हुआ, अभी उपलब्ध नहीं"), color = Color.WHITE)
            road.text(t("Heart rhythm (AFib) from the camera, hearing (digits in noise, like WHO's hearWHO), oxygen level, anaemia from a nail photo, cough sounds.",
                "कैमरा से दिल की लय (AFib), सुनने की जाँच (WHO hearWHO जैसी), ऑक्सीजन, नाख़ून की फ़ोटो से ख़ून की कमी, खाँसी की आवाज़।"), 15f)
            road.muted(t("These look for illness, so they need clinical studies and approval as medical device software (CDSCO in India, FDA in the US) before Healix can offer them.",
                "ये बीमारी पहचानने के लिए हैं, इसलिए Healix में आने से पहले इन्हें क्लिनिकल अध्ययन और मेडिकल डिवाइस सॉफ़्टवेयर की मंज़ूरी चाहिए (भारत में CDSCO, अमेरिका में FDA)।"))
        }
        onMenu = true
        if (!inline) { backIcon.visibility = View.INVISIBLE; headerBar?.visibility = View.GONE }
    }

    /** One check as a white card: tinted tile, name (and NEW), how to do it, last result. */
    private fun checkRow(k: LabIntent.Kind, how: String, isNew: Boolean): View {
        val ch = Catalog.byKind(k)!!
        val (fg, bg) = K.tint(ch.key)
        val row = K.row(activity)
        row.background = K.card(activity, 20)
        row.setPadding(dp(14), dp(14), dp(14), dp(14))
        row.addView(K.tile(activity, if (k == LabIntent.Kind.FINGER_PULSE) Ic.HEART_PULSE else ch.icon, fg, bg, 48, 24, 14))
        val tc = K.column(activity)
        tc.setPadding(dp(14), 0, dp(8), 0)
        val nameRow = K.row(activity)
        val shortName = when (k) {
            LabIntent.Kind.FINGER_PULSE -> t("Heart rate", "धड़कन")
            LabIntent.Kind.WALK_TEST -> t("Walk test", "चलने की जाँच")
            LabIntent.Kind.TAPPING -> t("Finger tapping", "उँगली की रफ़्तार")
            else -> t(ch.en, ch.hi)
        }
        nameRow.addView(K.text(activity, shortName, 16f, Fx.INK, bold = true))
        if (isNew) nameRow.addView(K.badge(activity, t("NEW", "नई")), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        tc.addView(nameRow)
        tc.addView(K.text(activity, how, 13f, Fx.SUB), K.lp(top = dp(3)))
        val last = LabStore.last(activity, ch.key)
        if (last != null) tc.addView(K.text(activity, t("Last: ", "पिछली बार: ") + last.text + " · " + K.ago(last.at, hindi), 13f, Fx.GOOD, bold = true), K.lp(top = dp(3)))
        else tc.addView(K.text(activity, t("Not done yet", "अभी नहीं की"), 13f, Fx.SUB, bold = true), K.lp(top = dp(3)))
        row.addView(tc, K.weight())
        row.addView(IconView(activity, Ic.CHEVRON, 0xFF9AA8BA.toInt()), LinearLayout.LayoutParams(dp(20), dp(20)))
        row.contentDescription = shortName
        Fx.pressable(row)
        row.setOnClickListener { showIntro(k) }
        return row
    }

    // --- instructions ----------------------------------------------------------

    private fun showIntro(kind: LabIntent.Kind) {
        if (kind == LabIntent.Kind.MENU) { showMenu(); return }
        val ch = Catalog.byKind(kind) ?: run { showMenu(); return }
        page(t(ch.en, ch.hi)) { c ->
            when (kind) {
                LabIntent.Kind.FINGER_PULSE -> {
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Sit and rest for a minute.\n2. Cover the back camera and the flash fully with your fingertip.\n3. Press lightly, don't squeeze, and keep still.\n4. The flash will be on for about 35 seconds; it can feel warm.",
                        "1. एक मिनट आराम से बैठें।\n2. पीछे का कैमरा और फ़्लैश उँगली के सिरे से पूरा ढकें।\n3. हल्का दबाएँ, ज़ोर से नहीं, और हिलें नहीं।\n4. फ़्लैश लगभग 35 सेकंड जलेगा; थोड़ा गरम लग सकता है।"))
                    c.muted(t("How it works: each heartbeat pushes a little more blood into your fingertip, which changes how much flash light gets through. Studies comparing this with ECG found close agreement when people kept still.",
                        "कैसे काम करता है: हर धड़कन पर उँगली में थोड़ा ज़्यादा ख़ून आता है, जिससे फ़्लैश की रोशनी बदलती है।"))
                }
                LabIntent.Kind.FACE_PULSE -> {
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Sit in good, steady light, facing a window or lamp.\n2. Rest the phone on a table or hold it still at arm's length.\n3. Keep your face in the circle and don't talk for 30 seconds.",
                        "1. अच्छी, स्थिर रोशनी में बैठें।\n2. फ़ोन मेज़ पर टिकाएँ या हाथ भर दूरी पर स्थिर रखें।\n3. चेहरा गोले में रखें और 30 सेकंड न बोलें।"))
                    c.muted(t("Experimental: face readings depend a lot on light, movement and skin tone, and are less accurate than the fingertip check. Use the fingertip check if the two differ.",
                        "प्रयोग: चेहरे से रीडिंग रोशनी, हिलने और त्वचा के रंग पर निर्भर है, और उँगली वाली जाँच से कम सटीक है।"))
                }
                LabIntent.Kind.BREATHING -> {
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Lie on your back and relax.\n2. Put the phone on your chest or upper belly, screen up.\n3. Breathe normally and keep still for 60 seconds. A beep tells you it's done.",
                        "1. पीठ के बल लेटें और आराम करें।\n2. फ़ोन छाती या पेट के ऊपर रखें, स्क्रीन ऊपर।\n3. सामान्य साँस लें और 60 सेकंड हिलें नहीं। बीप पर जाँच पूरी।"))
                    c.muted(t("How it works: the motion sensor feels your chest rise and fall.", "कैसे काम करता है: मोशन सेंसर छाती का उठना-गिरना महसूस करता है।"))
                }
                LabIntent.Kind.SIT_TO_STAND -> {
                    val safe = c.card(t("Safety first", "पहले सुरक्षा"), color = Ui.DANGER_LIGHT)
                    safe.text(t("Use a sturdy chair without wheels, pushed against a wall. Skip this check if you feel unsteady, have pain, or have been told not to exert yourself. Have someone nearby if you can.",
                        "बिना पहियों वाली मज़बूत कुर्सी दीवार से लगाकर रखें। चक्कर, दर्द हो या डॉक्टर ने मना किया हो तो यह जाँच न करें। हो सके तो कोई पास रहे।"), 15f)
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Sit on the chair, feet flat.\n2. Hold the phone flat against your chest with both arms crossed over it.\n3. After the beeps, stand up fully and sit down 5 times as fast as you safely can.\n4. Healix counts the stands and stops after the fifth.",
                        "1. कुर्सी पर बैठें, पैर ज़मीन पर।\n2. फ़ोन छाती से लगाएँ, दोनों हाथ उस पर क्रॉस करें।\n3. बीप के बाद 5 बार पूरा खड़े हों और बैठें, जितना जल्दी सुरक्षित हो।\n4. Healix गिनती करेगा और पाँचवीं बार पर रुकेगा।"))
                }
                LabIntent.Kind.NEAR_VISION -> {
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Wear your reading glasses if you use them.\n2. Hold the phone 40 cm from your eyes (a little more than a ruler's length).\n3. Cover one eye. Tap the arrow for the way the E's arms point. Tap \"Can't see\" if you can't tell.\n4. Then the other eye.",
                        "1. पढ़ने का चश्मा हो तो पहनें।\n2. फ़ोन आँखों से 40 सेमी दूर रखें (स्केल से थोड़ा ज़्यादा)।\n3. एक आँख ढकें। E की भुजाएँ जिस तरफ़ हैं वह तीर दबाएँ। न दिखे तो \"नहीं दिख रहा\"।\n4. फिर दूसरी आँख।"))
                }
                LabIntent.Kind.WALK_TEST -> {
                    val safe = c.card(t("Safety first", "पहले सुरक्षा"), color = Ui.DANGER_LIGHT)
                    safe.text(t("Walk at your normal, safe pace, never rushing. Use your usual stick or walker. Have someone beside you if you're unsteady.",
                        "अपनी सामान्य, सुरक्षित रफ़्तार से चलें, जल्दी न करें। छड़ी या वॉकर इस्तेमाल करते हों तो साथ रखें। लड़खड़ाते हों तो कोई साथ रहे।"), 15f)
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Put a mark on the floor 3 metres (about 4 big steps) in front of a chair.\n2. Sit back in the chair. Put the phone in your trouser pocket, or hold it to your chest.\n3. After the beeps, stand up, walk to the mark, turn, walk back and sit down.\n4. Sit still at the end; Healix stops on its own.",
                        "1. कुर्सी के सामने 3 मीटर (लगभग 4 बड़े क़दम) पर ज़मीन पर निशान रखें।\n2. कुर्सी पर पीछे टिककर बैठें। फ़ोन पैंट की जेब में रखें या छाती से लगाएँ।\n3. बीप के बाद उठें, निशान तक चलें, मुड़ें, वापस आकर बैठें।\n4. आख़िर में स्थिर बैठें; Healix ख़ुद रुक जाएगा।"))
                    c.muted(t("Why: this is the Timed Up and Go test that doctors use. The US CDC's STEADI falls programme counts 12 seconds or more as a sign of higher fall risk.",
                        "क्यों: यह टाइम्ड अप एंड गो टेस्ट है जो डॉक्टर इस्तेमाल करते हैं। CDC का STEADI कार्यक्रम 12 सेकंड या ज़्यादा को गिरने के ज़्यादा ख़तरे का संकेत मानता है।"))
                }
                LabIntent.Kind.BALANCE -> {
                    val safe = c.card(t("Safety first", "पहले सुरक्षा"), color = Ui.DANGER_LIGHT)
                    safe.text(t("Stand next to a wall or a sturdy table you can hold if you wobble. Stop at once if you feel dizzy.",
                        "दीवार या मज़बूत मेज़ के पास खड़े हों ताकि डगमगाने पर पकड़ सकें। चक्कर लगे तो तुरंत रुकें।"), 15f)
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Stand with your feet together, eyes open, looking ahead.\n2. Hold the phone flat against your chest with both hands.\n3. After the beeps, stay as still as you can for 20 seconds.",
                        "1. पैर मिलाकर, आँखें खुली, सामने देखते हुए खड़े हों।\n2. फ़ोन दोनों हाथों से छाती से सपाट लगाएँ।\n3. बीप के बाद 20 सेकंड जितना हो सके स्थिर रहें।"))
                    c.muted(t("Why: the motion sensor measures how much your body sways. Compare with your own earlier results; there's no agreed normal number for a phone.",
                        "क्यों: मोशन सेंसर मापता है कि शरीर कितना हिलता है। अपने पिछले नतीजों से तुलना करें।"))
                }
                LabIntent.Kind.STEADINESS -> {
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Sit or stand comfortably.\n2. Hold the phone flat in one hand, arm straight out in front of you, screen up.\n3. After the beeps, hold it as still as you can for 15 seconds.",
                        "1. आराम से बैठें या खड़े हों।\n2. एक हाथ में फ़ोन सपाट पकड़ें, हाथ सामने सीधा, स्क्रीन ऊपर।\n3. बीप के बाद 15 सेकंड जितना हो सके स्थिर रखें।"))
                    c.muted(t("Why: the motion sensor measures small, fast shaking of the hand. Caffeine, tiredness and some medicines change it. A shake that grows over weeks is worth telling a doctor.",
                        "क्यों: मोशन सेंसर हाथ का बारीक, तेज़ कंपन मापता है। चाय-कॉफ़ी, थकान और कुछ दवाएँ इसे बदलती हैं। हफ़्तों में बढ़ता कंपन डॉक्टर को बताएँ।"))
                }
                LabIntent.Kind.TAPPING -> {
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Put the phone on a table.\n2. With your right index finger, tap the two circles in turn, left, right, left, right, as fast as you can for 10 seconds.\n3. Then the same with your left hand.",
                        "1. फ़ोन मेज़ पर रखें।\n2. दाहिने हाथ की उँगली से दोनों गोलों पर बारी-बारी, बायाँ, दायाँ, 10 सेकंड जितना तेज़ हो टैप करें।\n3. फिर बाएँ हाथ से।"))
                    c.muted(t("Why: tapping speed and rhythm reflect fine movement. Doctors use the same task; compare with your own earlier results.",
                        "क्यों: टैप की रफ़्तार और लय बारीक हरकत दिखाती है। अपने पिछले नतीजों से तुलना करें।"))
                }
                LabIntent.Kind.REACTION -> {
                    c.heading(t("How to do it", "कैसे करें"))
                    c.text(t("1. Hold the phone comfortably.\n2. Wait while the circle is grey. Tap it the moment it turns green.\n3. Five tries. Tapping too early doesn't count.",
                        "1. फ़ोन आराम से पकड़ें।\n2. गोला धूसर रहे तब तक रुकें। हरा होते ही टैप करें।\n3. पाँच बार। पहले टैप करना नहीं गिना जाता।"))
                    c.muted(t("Why: reaction time shows alertness. It slows with tiredness, poor sleep, alcohol and some medicines.",
                        "क्यों: प्रतिक्रिया समय सतर्कता दिखाता है। थकान, कम नींद, शराब और कुछ दवाओं से धीमा होता है।"))
                }
                else -> {}
            }
            disclaimer(c)
            c.button(t("Start", "शुरू करें")) { start(kind) }
            c.button(t("Back to health checks", "जाँचों पर वापस"), primary = false) { showMenu() }
        }
    }

    private fun start(kind: LabIntent.Kind) {
        val camera = kind == LabIntent.Kind.FINGER_PULSE || kind == LabIntent.Kind.FACE_PULSE
        if (camera && Build.VERSION.SDK_INT >= 23 &&
            activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingCamera = kind
            activity.requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
            return
        }
        when (kind) {
            LabIntent.Kind.FINGER_PULSE -> runPulse(face = false)
            LabIntent.Kind.FACE_PULSE -> runPulse(face = true)
            LabIntent.Kind.BREATHING -> runBreathing()
            LabIntent.Kind.SIT_TO_STAND -> runStands()
            LabIntent.Kind.NEAR_VISION -> runVision()
            LabIntent.Kind.WALK_TEST -> runTug()
            LabIntent.Kind.BALANCE -> runStill(LabIntent.Kind.BALANCE)
            LabIntent.Kind.STEADINESS -> runStill(LabIntent.Kind.STEADINESS)
            LabIntent.Kind.TAPPING -> runTapping()
            LabIntent.Kind.REACTION -> runReaction()
            else -> showMenu()
        }
    }

    fun onCameraPermission(granted: Boolean) {
        val k = pendingCamera ?: return
        pendingCamera = null
        if (granted) start(k) else page(t("Camera needed", "कैमरा चाहिए")) { c ->
            c.text(t("This check reads colour from the camera, so it needs the camera permission. The picture is never saved or sent; only the average colour is used.",
                "यह जाँच कैमरे से रंग पढ़ती है, इसलिए कैमरे की अनुमति चाहिए। तस्वीर कभी सेव या भेजी नहीं जाती।"))
            c.button(t("Try again", "फिर कोशिश करें")) { start(k) }
            c.button(t("Back to health checks", "जाँचों पर वापस"), primary = false) { showMenu() }
        }
    }

    // --- running views -----------------------------------------------------------

    /**
     * The balance and hand-steadiness screen from the design: a ring that empties as the
     * seconds count down, the instruction, a live "sway right now" target, and Stop.
     */
    private inner class StillView(title: String, private val balance: Boolean, private val length: Double) {
        private val ring = RingTimer(activity)
        private val number = K.heading(activity, "3", 72f)
        private val unit = K.text(activity, "", 15f, Fx.SUB, bold = true)
        private val target = SwayTarget(activity)
        private val swayLabel = K.text(activity, t("Low · you're steady", "कम · आप स्थिर हैं"), 17f, Fx.GOOD, bold = true)
        private val xs = ArrayDeque<Double>(); private val ys = ArrayDeque<Double>()

        init {
            onMenu = false
            header(title)
            val chip = K.row(activity)
            chip.background = Ui.rounded(Fx.GOOD_BG, 14, activity)
            chip.setPadding(dp(10), dp(6), dp(10), dp(6))
            chip.addView(IconView(activity, Ic.SPEAKER, Fx.GOOD), LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(6) })
            chip.addView(K.text(activity, t("Beeps on", "बीप चालू"), 12f, Fx.GOOD, bold = true))
            headRight.addView(chip)
            content.removeAllViews()
            val root = K.column(activity)
            root.setPadding(dp(20), dp(8), dp(20), dp(24))
            val ringBox = FrameLayout(activity)
            ringBox.addView(ring, FrameLayout.LayoutParams(dp(248), dp(248), Gravity.CENTER))
            val mid = K.column(activity)
            mid.setGravity(Gravity.CENTER)
            number.gravity = Gravity.CENTER
            unit.gravity = Gravity.CENTER
            mid.addView(number)
            mid.addView(unit, K.lp(top = dp(2)))
            ringBox.addView(mid, FrameLayout.LayoutParams(dp(248), dp(248), Gravity.CENTER))
            root.addView(ringBox, K.lp(h = dp(248), top = dp(18)))
            val h = K.heading(activity, if (balance) t("Stand still, feet together", "पैर मिलाकर स्थिर खड़े रहें") else t("Hold your arm out, still", "हाथ आगे करके स्थिर रखें"), 22f)
            h.gravity = Gravity.CENTER
            root.addView(h, K.lp(top = dp(22)))
            val sub = K.text(activity, if (balance) t("Keep the phone pressed to your chest. Look straight ahead.", "फ़ोन छाती से दबाकर रखें। सीधे सामने देखें।")
                else t("Phone flat in your hand, screen up. Keep your arm straight.", "फ़ोन हथेली पर सपाट, स्क्रीन ऊपर। हाथ सीधा रखें।"), 15f, Fx.SUB)
            sub.gravity = Gravity.CENTER
            root.addView(sub, K.lp(top = dp(8)))
            val box = K.row(activity)
            box.background = Ui.rounded(Fx.CANVAS, 18, activity)
            box.setPadding(dp(16), dp(14), dp(16), dp(14))
            box.addView(target, LinearLayout.LayoutParams(dp(64), dp(64)))
            val w = K.column(activity)
            w.setPadding(dp(16), 0, 0, 0)
            w.addView(K.text(activity, if (balance) t("Sway right now", "अभी का हिलना") else t("Shake right now", "अभी का कंपन"), 13f, Fx.SUB, bold = true))
            w.addView(swayLabel, K.lp(top = dp(3)))
            box.addView(w, K.weight())
            root.addView(box, K.lp(top = dp(22)))
            val chips = K.row(activity)
            for ((ic, label) in if (balance) listOf(Ic.CHECK to t("Phone at chest", "फ़ोन छाती पर"), Ic.CHECK to t("Next to a wall", "दीवार के पास"))
                                else listOf(Ic.CHECK to t("Arm straight", "हाथ सीधा"), Ic.CHECK to t("Phone flat", "फ़ोन सपाट"))) {
                val c = K.row(activity, Gravity.CENTER)
                c.background = Ui.rounded(Color.WHITE, 12, activity, Fx.GLASS_LINE)
                c.addView(IconView(activity, ic, Fx.TEAL), LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(6) })
                c.addView(K.text(activity, label, 13f, Fx.SUB2, bold = true))
                chips.addView(c, K.weight(h = dp(36), start = if (chips.childCount > 0) dp(8) else 0))
            }
            root.addView(chips, K.lp(top = dp(12)))
            val note = K.text(activity, if (balance) t("Feel unsteady? Hold the wall and tap Stop.", "डगमगा रहे हैं? दीवार पकड़ें और रोकें दबाएँ।")
                else t("Arm tired? Lower it and tap Stop.", "हाथ थक गया? नीचे करें और रोकें दबाएँ।"), 13f, Fx.SUB)
            note.gravity = Gravity.CENTER
            root.addView(note, K.lp(top = dp(22)))
            root.addView(K.secondary(activity, t("Stop", "रोकें"), Ic.STOP) { stop(); showMenu() }, K.lp(h = dp(56), top = dp(12)))
            val sv = ScrollView(activity)
            sv.addView(root)
            content.addView(sv)
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            ring.fraction = 1f
        }

        fun count(n: Int, label: String) { number.text = "$n"; unit.text = label }

        fun progress(done: Float, left: Int) {
            ring.animateTo(1f - done.coerceIn(0f, 1f))
            number.text = "$left"
            unit.text = t("seconds left", "सेकंड बाक़ी")
        }

        /** Live sway: the spread of the last second of side-to-side readings. */
        fun feed(x: Double, y: Double) {
            xs.addLast(x); ys.addLast(y)
            while (xs.size > 60) { xs.removeFirst(); ys.removeFirst() }
            if (xs.size < 10 || xs.size % 4 != 0) return
            val mx = xs.average(); val my = ys.average()
            val dx = x - mx; val dy = y - my
            var v = 0.0
            for (i in xs.indices) { val a = xs.elementAt(i) - mx; val b = ys.elementAt(i) - my; v += a * a + b * b }
            val sd = Math.sqrt(v / xs.size)
            target.move((dx / 0.6).toFloat(), (dy / 0.6).toFloat())
            val (label, color) = when {
                sd < 0.08 -> (if (balance) t("Low · you're steady", "कम · आप स्थिर हैं") else t("Low · very steady", "कम · बहुत स्थिर")) to Fx.GOOD
                sd < 0.25 -> t("Some movement", "थोड़ी हलचल") to Fx.WATCH
                else -> t("A lot of movement", "बहुत हलचल") to Fx.URGENT
            }
            swayLabel.text = label
            swayLabel.setTextColor(color)
        }
    }

    /** Big number, status line, live wave and progress, plus a Stop button. */
    private inner class RunView(title: String, withPreview: Boolean) {
        val root = LinearLayout(activity)
        val big = TextView(activity)
        val status = TextView(activity)
        val wave = WaveView(activity)
        var preview: TextureView? = null

        init {
            onMenu = false
            header(title)
            root.orientation = LinearLayout.VERTICAL
            root.setGravity(Gravity.CENTER_HORIZONTAL)
            root.setPadding(dp(16), dp(16), dp(16), dp(16))
            if (withPreview) {
                val box = FrameLayout(activity)
                val tv = TextureView(activity)
                box.addView(tv, FrameLayout.LayoutParams(dp(220), dp(220), Gravity.CENTER))
                val ring = RingView(activity)
                box.addView(ring, FrameLayout.LayoutParams(dp(220), dp(220), Gravity.CENTER))
                root.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(230)))
                preview = tv
            }
            big.textSize = 64f
            big.setTextColor(Fx.INK)
            big.gravity = Gravity.CENTER
            big.typeface = Type.heading(activity)
            root.addView(big)
            status.textSize = 17f
            status.setTextColor(Ui.TEXT)
            status.gravity = Gravity.CENTER
            status.setPadding(dp(8), dp(6), dp(8), dp(12))
            root.addView(status)
            root.addView(wave, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)))
            val stopB = K.secondary(activity, t("Stop", "रोकें"), Ic.STOP) { stop(); showMenu() }
            root.addView(stopB, K.lp(h = dp(56), top = dp(20)))
            content.removeAllViews()
            val sv = ScrollView(activity)
            sv.addView(root)
            content.addView(sv)
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun beep(long: Boolean = false) {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            tg.startTone(if (long) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP, if (long) 400 else 150)
            main.postDelayed({ tg.release() }, 700)
        } catch (_: Throwable) {}
    }

    // --- heart rate (fingertip or face) -------------------------------------------

    private fun runPulse(face: Boolean) {
        val title = if (face) t("Heart rate · face", "धड़कन · चेहरा") else t("Heart rate · fingertip", "धड़कन · उँगली")
        val rv = RunView(title, withPreview = face)
        val settle = 3.0
        val length = 30.0
        val ts = ArrayList<Double>(1200); val rs = ArrayList<Double>(1200); val gs = ArrayList<Double>(1200); val bs = ArrayList<Double>(1200)
        var begin = -1.0
        var lastLive = 0.0
        var cam: CameraPpg? = null
        var finished = false
        rv.big.text = "--"
        rv.status.text = t("Starting the camera…", "कैमरा शुरू हो रहा है…")
        onBusy(true, t("Lab agent: reading your pulse", "लैब एजेंट: नब्ज़ पढ़ रहा है"))

        fun finish() {
            if (finished) return
            finished = true
            stop()
            val tA = ts.toDoubleArray()
            val res = if (face) PulseAnalyzer.face(tA, rs.toDoubleArray(), gs.toDoubleArray(), bs.toDoubleArray())
                      else PulseAnalyzer.fingertip(tA, rs.toDoubleArray())
            val key = if (face) "pulse_face" else "pulse_finger"
            if (res.bpm == null) {
                showResult(title, null, null, Quality.POOR,
                    t("Healix couldn't get a steady reading. Keep still, " + (if (face) "use brighter, steady light and keep your face in the circle." else "cover the camera and flash fully and press lightly.") + " Then try again.",
                      "स्थिर रीडिंग नहीं मिली। हिलें नहीं, " + (if (face) "अच्छी रोशनी में चेहरा गोले में रखें।" else "कैमरा और फ़्लैश पूरा ढकें और हल्का दबाएँ।") + " फिर कोशिश करें।"),
                    res.wave, face.let { if (it) LabIntent.Kind.FACE_PULSE else LabIntent.Kind.FINGER_PULSE }, null)
                return
            }
            val bpm = Math.round(res.bpm).toInt()
            val text = "$bpm bpm"
            LabStore.add(activity, key, bpm.toDouble(), text)
            val notes = mutableListOf<String>()
            PulseAnalyzer.restingNote(res.bpm, hindi)?.let { notes += it } ?: notes.add(t("This is inside the usual resting range for adults (50 to 100).", "यह बड़ों की आराम की आम सीमा (50 से 100) में है।"))
            if (res.rmssdMs != null && !face) LabStore.add(activity, "hrv", Math.round(res.rmssdMs).toDouble(), "${Math.round(res.rmssdMs)} ms")
            if (res.rmssdMs != null) notes += t("Beat-to-beat variation (RMSSD): about ${Math.round(res.rmssdMs)} ms. It changes with rest, stress, sleep and age, so compare only with your own past readings.",
                "धड़कनों के बीच का अंतर (RMSSD): लगभग ${Math.round(res.rmssdMs)} ms। यह आराम, तनाव, नींद और उम्र से बदलता है।")
            if (face) notes += t("Face readings are experimental; the fingertip check is more reliable.", "चेहरे की रीडिंग प्रयोग है; उँगली वाली जाँच ज़्यादा भरोसेमंद है।")
            showResult(title, text, t("heart rate", "धड़कन"), res.quality, notes.joinToString("\n\n"), res.wave,
                if (face) LabIntent.Kind.FACE_PULSE else LabIntent.Kind.FINGER_PULSE,
                t("My phone heart-rate check showed $bpm beats a minute. What does that mean?", "फ़ोन की जाँच में मेरी धड़कन $bpm प्रति मिनट आई। इसका क्या मतलब है?"))
        }

        val listener = object : CameraPpg.Listener {
            override fun onCameraStarted(torch: Boolean) {
                rv.status.text = if (face) t("Hold still and keep your face in the circle", "हिलें नहीं, चेहरा गोले में रखें")
                    else if (torch) t("Cover the camera and flash with your fingertip", "कैमरा और फ़्लैश उँगली से ढकें")
                    else t("No flash on this phone; use bright light behind your finger", "इस फ़ोन में फ़्लैश नहीं; उँगली के पीछे तेज़ रोशनी रखें")
            }
            override fun onCameraError(message: String) {
                stop()
                page(title) { c -> c.text(message); c.button(t("Back to health checks", "जाँचों पर वापस")) { showMenu() } }
            }
            override fun onFrame(t: Double, r: Double, g: Double, b: Double) {
                if (finished) return
                val ok = if (face) (r + g + b) / 3 > 45 else PulseAnalyzer.fingerCovers(r, g, b)
                if (!ok) {
                    // Start over until the finger covers the camera (or the face is lit).
                    begin = -1.0; ts.clear(); rs.clear(); gs.clear(); bs.clear()
                    rv.big.text = "--"
                    rv.status.text = if (face) t("Too dark. Move to brighter light.", "बहुत अँधेरा। रोशनी में जाएँ।")
                        else t("Cover the camera and flash fully", "कैमरा और फ़्लैश पूरा ढकें")
                    rv.wave.progress = 0f
                    rv.wave.invalidate()
                    return
                }
                if (begin < 0) begin = t
                val el = t - begin
                if (el < settle) {
                    rv.status.text = t("Hold still…", "हिलें नहीं…")
                    return
                }
                ts += t; rs += r; gs += g; bs += b
                val done = el - settle
                rv.wave.progress = (done / length).toFloat().coerceIn(0f, 1f)
                // Live wave: the last 5 seconds, with the slow drift removed.
                val n = rs.size
                val from = (n - 150).coerceAtLeast(0)
                val sig = DoubleArray(n - from) { i ->
                    val k = from + i
                    val lo = (k - 15).coerceAtLeast(0); val hi = (k + 15).coerceAtMost(n - 1)
                    var s = 0.0; for (j in lo..hi) s += if (face) gs[j] else rs[j]
                    val v = if (face) gs[k] else rs[k]
                    -(v - s / (hi - lo + 1))
                }
                rv.wave.values = Range01.scale(sig)
                rv.wave.invalidate()
                rv.status.text = t("Measuring… ${(length - done).toInt().coerceAtLeast(0)} s left", "माप रहे हैं… ${(length - done).toInt().coerceAtLeast(0)} सेकंड बाकी")
                if (done >= 10 && done - lastLive >= 2) {
                    lastLive = done
                    val tA = ts.toDoubleArray()
                    val live = if (face) PulseAnalyzer.face(tA, rs.toDoubleArray(), gs.toDoubleArray(), bs.toDoubleArray())
                               else PulseAnalyzer.fingertip(tA, rs.toDoubleArray())
                    rv.big.text = live.bpm?.let { "${Math.round(it)}" } ?: "--"
                }
                if (done >= length) finish()
            }
        }

        fun startCam(st: SurfaceTexture?) {
            val c = CameraPpg(activity, face, st, listener)
            cam = c
            c.start()
        }
        stopRun = { finished = true; cam?.stop() }
        val tv = rv.preview
        if (face && tv != null) {
            if (tv.isAvailable) startCam(tv.surfaceTexture) else tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) { if (stopRun != null && !finished) startCam(s) }
                override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { cam?.stop(); return true }
                override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
            }
        } else startCam(null)
    }

    // --- breathing rate ------------------------------------------------------------

    private fun runBreathing() {
        val title = t("Breathing rate", "साँस की रफ़्तार")
        val rv = RunView(title, withPreview = false)
        val settle = 5.0
        val length = 60.0
        val ts = ArrayList<Double>(4000); val xs = ArrayList<Double>(4000); val ys = ArrayList<Double>(4000); val zs = ArrayList<Double>(4000)
        var finished = false
        var smooth = Double.NaN
        val live = ArrayDeque<Double>()
        rv.big.text = "60"
        rv.status.text = t("Lie still with the phone on your chest", "फ़ोन छाती पर रखकर स्थिर लेटें")
        onBusy(true, t("Lab agent: counting your breaths", "लैब एजेंट: साँसें गिन रहा है"))
        var motion: Motion? = null
        fun finish() {
            if (finished) return
            finished = true
            stop()
            beep(long = true)
            val res = BreathAnalyzer.analyze(ts.toDoubleArray(), xs.toDoubleArray(), ys.toDoubleArray(), zs.toDoubleArray())
            val rate = res.perMinute
            if (rate == null) {
                showResult(title, null, null, Quality.POOR,
                    if (res.tooMuchMovement) t("The phone moved too much. Lie down, rest the phone on your chest without holding it, and try again.", "फ़ोन बहुत हिला। लेटें, फ़ोन छाती पर बिना पकड़े रखें और फिर कोशिश करें।")
                    else t("Healix couldn't find a steady breathing rhythm. Breathe normally, keep still and try again.", "साँस की स्थिर लय नहीं मिली। सामान्य साँस लें, स्थिर रहें और फिर कोशिश करें।"),
                    res.wave, LabIntent.Kind.BREATHING, null)
                return
            }
            val r = Math.round(rate).toInt()
            val text = t("$r breaths a minute", "$r साँस प्रति मिनट")
            LabStore.add(activity, "breathing", r.toDouble(), "$r /min")
            val note = BreathAnalyzer.note(rate, hindi) ?: t("This is inside the usual resting range for adults (12 to 20 a minute).", "यह बड़ों की आराम की आम सीमा (12 से 20 प्रति मिनट) में है।")
            showResult(title, text, t("at rest", "आराम में"), res.quality, note, res.wave, LabIntent.Kind.BREATHING,
                t("My phone breathing check showed $r breaths a minute. What does that mean?", "फ़ोन की जाँच में मेरी साँस $r प्रति मिनट आई। इसका क्या मतलब है?"))
        }
        val m = Motion(activity) { tt, x, y, z ->
            if (finished) return@Motion
            if (tt < settle) { rv.status.text = t("Settle and breathe normally…", "आराम से सामान्य साँस लें…"); return@Motion }
            ts += tt; xs += x; ys += y; zs += z
            val done = tt - settle
            smooth = if (smooth.isNaN()) z else smooth + 0.08 * (z - smooth)
            if (ts.size % 5 == 0) {
                live.addLast(smooth); while (live.size > 200) live.removeFirst()
                rv.wave.values = Range01.scale(live.toDoubleArray())
                rv.wave.progress = (done / length).toFloat().coerceIn(0f, 1f)
                rv.wave.invalidate()
                rv.big.text = "${(length - done).toInt().coerceAtLeast(0)}"
                rv.status.text = t("Breathe normally · seconds left", "सामान्य साँस लें · सेकंड बाकी")
            }
            if (done >= length) finish()
        }
        motion = m
        if (!m.available || !m.start()) {
            stop()
            page(title) { c -> c.text(t("This phone has no motion sensor, so this check can't run.", "इस फ़ोन में मोशन सेंसर नहीं है।")); c.button(t("Back to health checks", "जाँचों पर वापस")) { showMenu() } }
            return
        }
        stopRun = { finished = true; motion?.stop() }
    }

    // --- five chair stands ---------------------------------------------------------------

    private fun runStands() {
        val title = t("Leg strength · 5 chair stands", "पैरों की ताक़त · 5 बार उठना")
        val rv = RunView(title, withPreview = false)
        val counter = StandCounter(5)
        var goAt = -1.0
        var finished = false
        var lastBeep = 0
        var stands = 0
        rv.big.text = "3"
        rv.status.text = t("Sit still, phone held to your chest…", "स्थिर बैठें, फ़ोन छाती से लगाएँ…")
        onBusy(true, t("Lab agent: counting your stands", "लैब एजेंट: उठना-बैठना गिन रहा है"))
        var motion: Motion? = null
        fun finish(complete: Boolean, seconds: Double) {
            if (finished) return
            finished = true
            stop()
            beep(long = true)
            if (!complete) {
                showResult(title, null, null, Quality.POOR,
                    t("Healix counted ${counter.standsDone} of 5 stands in 60 seconds. If standing up is hard, that's worth mentioning to a doctor or physiotherapist. If the phone slipped, try again holding it flat to your chest.",
                      "60 सेकंड में 5 में से ${counter.standsDone} बार गिना। उठना मुश्किल लगे तो डॉक्टर या फ़िज़ियोथेरेपिस्ट को बताएँ।"),
                    DoubleArray(0), LabIntent.Kind.SIT_TO_STAND, null)
                return
            }
            val s = Math.round(seconds * 10) / 10.0
            val text = t("$s seconds", "$s सेकंड")
            LabStore.add(activity, "sit_to_stand", s, "$s s")
            val ref = StandCounter.reference.joinToString("\n") { (age, mean) -> t("Age $age: about $mean s on average", "उम्र $age: औसतन लगभग $mean सेकंड") }
            val note = t("Typical times for 5 stands:\n$ref\n\nIn older adults, taking longer than about 15 seconds is linked with a higher chance of falls; a doctor or physiotherapist can check strength and balance.",
                "5 बार उठने का आम समय:\n$ref\n\nबुज़ुर्गों में 15 सेकंड से ज़्यादा लगना गिरने के ज़्यादा ख़तरे से जुड़ा है; डॉक्टर या फ़िज़ियोथेरेपिस्ट ताक़त और संतुलन जाँच सकते हैं।")
            showResult(title, text, t("for 5 stands", "5 बार उठने में"), Quality.GOOD, note, DoubleArray(0), LabIntent.Kind.SIT_TO_STAND,
                t("My 5 chair stands took $s seconds on the phone check. How can I build leg strength safely?", "फ़ोन की जाँच में 5 बार कुर्सी से उठने में $s सेकंड लगे। पैरों की ताक़त सुरक्षित तरीके से कैसे बढ़ाऊँ?"))
        }
        val angles = ArrayDeque<Double>()
        val m = Motion(activity) { tt, x, y, z ->
            if (finished) return@Motion
            counter.feed(tt, x, y, z)
            // Countdown: beeps at 1, 2, 3 seconds, then go.
            if (goAt < 0) {
                val sec = tt.toInt()
                if (sec in 1..3 && sec > lastBeep) { lastBeep = sec; beep(); rv.big.text = "${4 - sec}" }
                if (tt >= 4.0) { goAt = tt; beep(long = true); rv.big.text = "0"; rv.status.text = t("Go! Stand up and sit down 5 times", "शुरू! 5 बार उठें और बैठें") }
                return@Motion
            }
            angles.addLast(counter.angle); while (angles.size > 250) angles.removeFirst()
            if (angles.size % 3 == 0) { rv.wave.values = Range01.scale(angles.toDoubleArray()); rv.wave.invalidate() }
            if (counter.standsDone != stands && counter.moves % 2 == 1) { stands = counter.standsDone; beep() }
            rv.big.text = "${counter.standsDone} / 5"
            rv.wave.progress = (counter.moves / 9f).coerceIn(0f, 1f)
            val el = tt - goAt
            rv.status.text = t("${el.toInt()} s", "${el.toInt()} सेकंड")
            if (counter.done) finish(true, el)
            else if (el > 60) finish(false, el)
        }
        motion = m
        if (!m.available || !m.start()) {
            stop()
            page(title) { c -> c.text(t("This phone has no motion sensor, so this check can't run.", "इस फ़ोन में मोशन सेंसर नहीं है।")); c.button(t("Back to health checks", "जाँचों पर वापस")) { showMenu() } }
            return
        }
        stopRun = { finished = true; motion?.stop() }
    }

    // --- v0.6 movement and reaction checks ----------------------------------------------

    private fun previous(key: String): Double? = LabStore.all(activity).lastOrNull { it.kind == key }?.value

    private fun noMotion(title: String) {
        stop()
        page(title) { c -> c.text(t("This phone has no motion sensor, so this check can't run.", "इस फ़ोन में मोशन सेंसर नहीं है।")); c.button(t("Back to health checks", "जाँचों पर वापस")) { showMenu() } }
    }

    /** Timed Up and Go: beeps, then times from "Go" until the person is sitting still again. */
    private fun runTug() {
        val title = t("Walk test (Up and Go)", "चलने की जाँच")
        val rv = RunView(title, withPreview = false)
        val timer = Mobility.TugTimer()
        var goAt = -1.0
        var lastBeep = 0
        var finished = false
        rv.big.text = "3"
        rv.status.text = t("Sit back in the chair…", "कुर्सी पर पीछे टिककर बैठें…")
        onBusy(true, t("Lab agent: timing your walk", "लैब एजेंट: चलने का समय"))
        var motion: Motion? = null
        fun finish(ok: Boolean, seconds: Double) {
            if (finished) return
            finished = true
            stop()
            beep(long = true)
            if (!ok) {
                showResult(title, null, null, Quality.POOR, t("Healix didn't see you sit still again within a minute. Try again, and sit still for a moment at the end.",
                    "एक मिनट में आपको वापस स्थिर बैठते नहीं देखा। फिर कोशिश करें, और आख़िर में एक पल स्थिर बैठें।"), DoubleArray(0), LabIntent.Kind.WALK_TEST, null)
                return
            }
            val s = Math.round(seconds * 10) / 10.0
            val before = previous("walk_test")
            LabStore.add(activity, "walk_test", s, "$s s")
            val note = Mobility.TugTimer.note(s, hindi) + (Mobility.compare(s, before, true, hindi)?.let { "\n\n$it" } ?: "")
            showResult(title, t("$s seconds", "$s सेकंड"), t("to stand, walk 3 m, turn, return and sit", "उठने, 3 मीटर चलने, मुड़ने, लौटने और बैठने में"),
                Quality.GOOD, note, DoubleArray(0), LabIntent.Kind.WALK_TEST,
                t("My walk test (Timed Up and Go) took $s seconds. How can I improve my balance and strength safely?",
                    "मेरी चलने की जाँच में $s सेकंड लगे। संतुलन और ताक़त सुरक्षित तरीके से कैसे बढ़ाऊँ?"))
        }
        val trace = ArrayDeque<Double>()
        val m = Motion(activity) { tt, x, y, z ->
            if (finished) return@Motion
            if (goAt < 0) {
                val sec = tt.toInt()
                if (sec in 1..3 && sec > lastBeep) { lastBeep = sec; beep(); rv.big.text = "${4 - sec}" }
                if (tt >= 4.0) { goAt = tt; beep(long = true); rv.status.text = t("Go! Stand up, walk, turn, come back, sit", "चलिए! उठें, चलें, मुड़ें, लौटें, बैठें") }
                return@Motion
            }
            val el = tt - goAt
            timer.feed(el, x, y, z)
            trace.addLast(Math.sqrt(x * x + y * y + z * z)); while (trace.size > 250) trace.removeFirst()
            if (trace.size % 3 == 0) { rv.wave.values = Range01.scale(trace.toDoubleArray()); rv.wave.invalidate() }
            rv.big.text = "${el.toInt()} s"
            if (timer.done) finish(true, timer.seconds)
            else if (el > 60) finish(false, el)
        }
        motion = m
        if (!m.available || !m.start()) { noMotion(title); return }
        stopRun = { finished = true; motion?.stop() }
    }

    /** Balance (20 s standing) or hand steadiness (15 s at arm's length): beeps, then record still. */
    private fun runStill(kind: LabIntent.Kind) {
        val balance = kind == LabIntent.Kind.BALANCE
        val title = if (balance) t("Balance", "संतुलन") else t("Hand steadiness", "हाथ की स्थिरता")
        val length = if (balance) 20.0 else 15.0
        val rv = StillView(title, balance, length)
        val ts = ArrayList<Double>(1500); val xs = ArrayList<Double>(1500); val ys = ArrayList<Double>(1500); val zs = ArrayList<Double>(1500)
        var goAt = -1.0
        var lastBeep = 0
        var finished = false
        rv.count(3, t("get ready", "तैयार हो जाइए"))
        onBusy(true, t("Lab agent: measuring", "लैब एजेंट: माप रहा है"))
        var motion: Motion? = null
        fun finish() {
            if (finished) return
            finished = true
            stop()
            beep(long = true)
            val tA = ts.toDoubleArray(); val xA = xs.toDoubleArray(); val yA = ys.toDoubleArray(); val zA = zs.toDoubleArray()
            if (balance) {
                val r = Mobility.sway(tA, xA, yA, zA)
                if (r.swayMilliG == null) {
                    showResult(title, null, null, Quality.POOR, if (r.stepped) t("It looks like you took a step or moved the phone. That's fine: hold on if you need to, and try again when ready.",
                        "लगता है आपने क़दम हिलाया या फ़ोन हिला। कोई बात नहीं: ज़रूरत हो तो सहारा लें, और तैयार हों तब फिर करें।")
                        else t("Not enough readings. Try again.", "पूरी रीडिंग नहीं मिली। फिर कोशिश करें।"), r.wave, kind, null)
                    return
                }
                val v = r.swayMilliG
                val before = previous("balance")
                LabStore.add(activity, "balance", v, "${v.f1()} sway")
                val note = (Mobility.compare(v, before, true, hindi) ?: t("This is your first balance reading. Repeat it every week or two at the same time of day to see changes.",
                    "यह आपकी पहली संतुलन रीडिंग है। बदलाव देखने के लिए हर एक-दो हफ़्ते, दिन के उसी समय दोहराएँ।")) + "\n\n" +
                    t("If you often feel unsteady or have fallen in the past year, ask a doctor or physiotherapist for a balance check, whatever this number says.",
                        "अगर अक्सर लड़खड़ाते हैं या पिछले साल गिरे हैं, तो यह नंबर जो भी हो, डॉक्टर या फ़िज़ियोथेरेपिस्ट से संतुलन की जाँच करवाएँ।")
                showResult(title, v.f1(), t("sway, in thousandths of g (lower is steadier)", "हिलना, g के हज़ारवें हिस्से में (कम यानी ज़्यादा स्थिर)"),
                    Quality.GOOD, note, r.wave, kind, t("My phone balance check showed some sway. What exercises improve balance safely?", "फ़ोन की संतुलन जाँच में कुछ हिलना दिखा। संतुलन सुधारने के सुरक्षित व्यायाम कौन से हैं?"))
            } else {
                val r = Mobility.tremor(tA, xA, yA, zA)
                if (r.shakeMilliG == null) {
                    showResult(title, null, null, Quality.POOR, t("The phone seems to have been put down or moved a lot. Hold it out in your hand and keep your arm still, then try again.",
                        "लगता है फ़ोन रख दिया गया या बहुत हिला। हाथ में पकड़कर बाँह स्थिर रखें, फिर कोशिश करें।"), r.wave, kind, null)
                    return
                }
                val v = r.shakeMilliG
                val before = previous("steadiness")
                LabStore.add(activity, "steadiness", v, "${v.f1()} shake")
                val hz = r.peakHz?.let { t(" The shake was strongest at about ${it.f1()} times a second.", " कंपन लगभग ${it.f1()} बार प्रति सेकंड पर सबसे ज़्यादा था।") } ?: ""
                val note = (Mobility.compare(v, before, true, hindi) ?: t("This is your first reading. Repeat it on other days to see your usual level.",
                    "यह आपकी पहली रीडिंग है। अपना सामान्य स्तर जानने के लिए और दिनों में दोहराएँ।")) + hz + "\n\n" +
                    t("Everyone's hand shakes a little. If you notice a shake that's new, growing, or there at rest, mention it to a doctor.",
                        "हर किसी का हाथ थोड़ा काँपता है। कंपन नया हो, बढ़ रहा हो, या आराम में भी हो, तो डॉक्टर को बताएँ।")
                showResult(title, v.f1(), t("shake, in thousandths of g (lower is steadier)", "कंपन, g के हज़ारवें हिस्से में (कम यानी ज़्यादा स्थिर)"),
                    Quality.GOOD, note, r.wave, kind, null)
            }
        }
        val live = ArrayDeque<Double>()
        val m = Motion(activity) { tt, x, y, z ->
            if (finished) return@Motion
            if (goAt < 0) {
                val sec = tt.toInt()
                if (sec in 1..3 && sec > lastBeep) { lastBeep = sec; beep(); rv.count(4 - sec, t("get ready", "तैयार हो जाइए")) }
                if (tt >= 4.0) { goAt = tt; beep(long = true); rv.count(length.toInt(), t("seconds left", "सेकंड बाक़ी")) }
                return@Motion
            }
            val el = tt - goAt
            ts += el; xs += x; ys += y; zs += z
            live.addLast(Math.sqrt(x * x + y * y + z * z)); while (live.size > 200) live.removeFirst()
            rv.feed(x, y)
            if (ts.size % 3 == 0) {
                rv.progress((el / length).toFloat(), (length - el).toInt().coerceAtLeast(0))
            }
            if (el >= length) finish()
        }
        motion = m
        if (!m.available || !m.start()) { noMotion(title); return }
        stopRun = { finished = true; motion?.stop() }
    }

    /** Finger tapping: two targets, 10 s per hand, right then left. */
    private fun runTapping() {
        val title = t("Finger tapping speed", "उँगली की रफ़्तार")
        val perHand = ArrayList<Mobility.TapResult>()
        onBusy(true, t("Lab agent: counting taps", "लैब एजेंट: टैप गिन रहा है"))
        fun hand(i: Int) {
            onMenu = false
            header(title)
            content.removeAllViews()
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val root = LinearLayout(activity)
            root.orientation = LinearLayout.VERTICAL
            root.setGravity(Gravity.CENTER_HORIZONTAL)
            root.setPadding(dp(16), dp(16), dp(16), dp(16))
            val head = W.text(activity, if (i == 0) t("Right hand, index finger", "दाहिना हाथ, तर्जनी") else t("Left hand, index finger", "बायाँ हाथ, तर्जनी"), 20f, Fx.NAVY, medium = true)
            head.gravity = Gravity.CENTER
            root.addView(head)
            val big = W.text(activity, t("Tap a circle to start", "शुरू करने के लिए गोला टैप करें"), 18f, Fx.SUB)
            big.gravity = Gravity.CENTER
            big.setPadding(0, dp(10), 0, dp(24))
            root.addView(big)
            val row = LinearLayout(activity)
            row.orientation = LinearLayout.HORIZONTAL
            row.setGravity(Gravity.CENTER)
            val times = ArrayList<Double>()
            var misses = 0
            var startNs = 0L
            var expect = 0
            var over = false
            val targets = (0..1).map { k ->
                val v = View(activity)
                v.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(Fx.INFO_BG); setStroke(dp(3), Fx.INDIGO) }
                row.addView(v, LinearLayout.LayoutParams(dp(120), dp(120)).apply { if (k == 0) marginEnd = dp(40) })
                v
            }
            fun paint() { targets.forEachIndexed { k, v -> (v.background as GradientDrawable).setColor(if (k == expect) Fx.INDIGO else Fx.INFO_BG) } }
            paint()
            val tick = object : Runnable {
                override fun run() {
                    if (over) return
                    val el = (System.nanoTime() - startNs) / 1e9
                    if (el >= 10) {
                        over = true
                        beep(long = true)
                        perHand += Mobility.taps(times, misses, 10.0)
                        if (i == 0) main.postDelayed({ hand(1) }, 600) else tapResult(title, perHand)
                        return
                    }
                    big.text = t("${times.size} taps · ${(10 - el).toInt()} s", "${times.size} टैप · ${(10 - el).toInt()} सेकंड")
                    main.postDelayed(this, 100)
                }
            }
            targets.forEachIndexed { k, v ->
                v.setOnTouchListener { _, ev ->
                    if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN && !over) {
                        if (startNs == 0L) { startNs = System.nanoTime(); main.post(tick) }
                        val el = (System.nanoTime() - startNs) / 1e9
                        if (k == expect) { times += el; expect = 1 - expect; paint() } else misses++
                    }
                    true
                }
            }
            root.addView(row)
            val stopB = W.pill(activity, t("Stop", "रोकें"), false) { over = true; stop(); showMenu() }
            root.addView(stopB, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)))
            content.addView(ScrollView(activity).apply { addView(root) })
            stopRun = { over = true }
        }
        hand(0)
    }

    private fun tapResult(title: String, hands: List<Mobility.TapResult>) {
        stopRun = null
        stop()
        val avg = Math.round(hands.map { it.perSecond }.average() * 10) / 10.0
        val before = previous("tapping")
        LabStore.add(activity, "tapping", avg, "${avg.f1()} taps/s")
        val lines = hands.mapIndexed { i, h -> (if (i == 0) t("Right", "दाहिना") else t("Left", "बायाँ")) + ": ${h.perSecond.f1()} " + t("taps a second", "टैप प्रति सेकंड") +
            (h.rhythmSpread?.let { t(", rhythm spread ${Math.round(it * 100)}%", ", लय में फ़र्क़ ${Math.round(it * 100)}%") } ?: "") }
        val note = lines.joinToString("\n") + "\n\n" + (Mobility.compare(avg, before, false, hindi) ?: t("Repeat it on other days to know your usual speed.", "अपनी सामान्य रफ़्तार जानने के लिए और दिनों में दोहराएँ।")) +
            "\n\n" + t("A big, lasting difference between your hands, or a slowdown over weeks, is worth mentioning to a doctor.", "दोनों हाथों में बड़ा और लगातार फ़र्क़, या हफ़्तों में धीमापन, डॉक्टर को बताएँ।")
        showResult(title, avg.f1(), t("taps a second, both hands", "टैप प्रति सेकंड, दोनों हाथ"), Quality.GOOD, note, DoubleArray(0), LabIntent.Kind.TAPPING, null)
    }

    /** Reaction time: tap when the circle turns green; five valid tries. */
    private fun runReaction() {
        val title = t("Reaction time", "प्रतिक्रिया समय")
        onMenu = false
        header(title)
        content.removeAllViews()
        onBusy(true, t("Lab agent: timing reactions", "लैब एजेंट: प्रतिक्रिया माप रहा है"))
        val tryLabel = K.text(activity, "", 13f, Fx.SUB, bold = true)
        headRight.addView(tryLabel)
        val root = K.column(activity)
        root.setPadding(dp(20), dp(10), dp(20), dp(24))
        val h = K.heading(activity, t("Tap when the circle turns green", "गोला हरा हो तो टैप करें"), 22f)
        h.gravity = Gravity.CENTER
        root.addView(h, K.lp(top = dp(10)))
        val sub = K.text(activity, t("Hold the phone in one hand. Tap with the thumb of the same hand.", "फ़ोन एक हाथ में पकड़ें। उसी हाथ के अँगूठे से टैप करें।"), 15f, Fx.SUB)
        sub.gravity = Gravity.CENTER
        root.addView(sub, K.lp(top = dp(6)))
        val circle = K.column(activity)
        circle.setGravity(Gravity.CENTER)
        val face = GradientDrawable().apply { setShape(GradientDrawable.OVAL) }
        circle.background = face
        val bigT = K.heading(activity, "", 40f, Color.WHITE).apply { gravity = Gravity.CENTER }
        val subT = K.text(activity, "", 15f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER }
        circle.addView(bigT)
        circle.addView(subT, K.lp(top = dp(6)))
        val holder = FrameLayout(activity)
        holder.addView(circle, FrameLayout.LayoutParams(dp(260), dp(260), Gravity.CENTER))
        root.addView(holder, K.lp(h = dp(260), top = dp(28)))
        val slots = K.row(activity)
        val slotViews = ArrayList<Pair<LinearLayout, TextView>>()
        for (i in 0 until 5) {
            val sl = K.column(activity)
            sl.setGravity(Gravity.CENTER)
            sl.addView(K.text(activity, t("Try ${i + 1}", "${i + 1}"), 11f, Fx.SUB, bold = true).apply { gravity = Gravity.CENTER })
            val ms = K.text(activity, "—", 15f, Fx.SUB, bold = true).apply { gravity = Gravity.CENTER }
            sl.addView(ms, K.lp(top = dp(2)))
            slots.addView(sl, K.weight(h = dp(62), start = if (i > 0) dp(8) else 0))
            slotViews += sl to ms
        }
        root.addView(slots, K.lp(top = dp(30)))
        val foot = K.row(activity)
        foot.addView(K.text(activity, t("Times in milliseconds", "समय मिलीसेकंड में"), 13f, Fx.SUB), K.weight())
        val avg = K.text(activity, t("No tries yet", "अभी कोई कोशिश नहीं"), 13f, Fx.INK, bold = true)
        foot.addView(avg)
        root.addView(foot, K.lp(top = dp(10)))
        val buttons = K.column(activity)
        root.addView(buttons, K.lp(top = dp(24)))
        content.addView(ScrollView(activity).apply { addView(root) })

        val results = ArrayList<Long>()
        var greenAt = 0L
        var phase = "start"   // start, wait, go, early, done
        val rnd = java.util.Random()
        fun paint() {
            val (bg, ring, big, small, smallColor) = when (phase) {
                "go" -> listOf(0xFF13794A.toInt(), 0xFFBFE8D3.toInt(), t("Tap!", "टैप!"), t("It is green", "हरा हो गया"), Color.WHITE)
                "early" -> listOf(Fx.AMBER, 0xFFF3DDB8.toInt(), t("Too soon", "बहुत जल्दी"), t("Tap to try again", "फिर से टैप करें"), Fx.AMBER_BG)
                "done" -> listOf(Fx.TEAL, 0xFFBFE8D3.toInt(), t("Done", "हो गया"), t("All 5 tries", "पाँचों कोशिशें"), Fx.GOOD_BG)
                "start" -> listOf(Fx.NAVY, 0xFFD5DFEC.toInt(), t("Start", "शुरू"), t("Tap to begin", "शुरू करने को टैप करें"), Fx.HERO_SUB)
                else -> listOf(Fx.NAVY, 0xFFD5DFEC.toInt(), t("Wait…", "रुकें…"), t("Get ready", "तैयार रहें"), Fx.HERO_SUB)
            }
            face.setColor(bg as Int); face.setStroke(dp(10), ring as Int)
            bigT.text = big as String; subT.text = small as String; subT.setTextColor(smallColor as Int)
            circle.contentDescription = big + ". " + small
            tryLabel.text = if (phase == "done") t("5 of 5", "5 में से 5") else t("Try ${minOf(results.size + 1, 5)} of 5", "5 में से ${minOf(results.size + 1, 5)}")
            slotViews.forEachIndexed { i, (sl, ms) ->
                val has = i < results.size
                sl.background = Ui.rounded(if (has) Fx.GOOD_BG else if (i == results.size && phase != "done") Fx.INFO_BG else Fx.CANVAS, 14, activity)
                ms.text = if (has) results[i].toString() else "—"
                ms.setTextColor(if (has) Fx.GOOD else Fx.SUB)
            }
            avg.text = if (results.isEmpty()) t("No tries yet", "अभी कोई कोशिश नहीं") else t("Average ${results.sum() / results.size} ms", "औसत ${results.sum() / results.size} ms")
        }
        val goGreen = Runnable {
            if (phase == "wait") {
                greenAt = System.nanoTime(); phase = "go"; paint()
                circle.scaleX = 0.94f; circle.scaleY = 0.94f
                circle.animate().scaleX(1f).scaleY(1f).setInterpolator(Fx.spring(2f)).setDuration(220).start()
            }
        }
        fun arm() {
            phase = "wait"; greenAt = 0L; paint()
            main.postDelayed(goGreen, (1200 + rnd.nextInt(1800)).toLong())
        }
        fun restart() {
            main.removeCallbacks(goGreen); results.clear(); buttons.removeAllViews(); phase = "start"; paint()
            stopRun = { phase = "done"; main.removeCallbacks(goGreen) }
            onBusy(true, t("Lab agent: timing reactions", "लैब एजेंट: प्रतिक्रिया माप रहा है"))
        }
        fun finished() {
            phase = "done"; paint()
            stopRun = null
            stop()
            buttons.removeAllViews()
            buttons.addView(K.primary(activity, t("Save result", "नतीजा सेव करें")) {
                val med = Mobility.reaction(results)
                if (med == null) { showResult(title, null, null, Quality.POOR, t("Not enough valid tries. Try again.", "पर्याप्त सही कोशिशें नहीं। फिर करें।"), DoubleArray(0), LabIntent.Kind.REACTION, null); return@primary }
                val before = previous("reaction")
                LabStore.add(activity, "reaction", med.toDouble(), "$med ms")
                val note = (Mobility.compare(med.toDouble(), before, true, hindi) ?: t("Most adults react in about 200 to 350 ms on a phone screen; it slows a little with age. Compare with your own results over time.",
                    "ज़्यादातर बड़े फ़ोन स्क्रीन पर लगभग 200 से 350 ms में प्रतिक्रिया देते हैं; उम्र के साथ थोड़ा धीमा होता है। समय के साथ अपने नतीजों से तुलना करें।")) +
                    "\n\n" + t("Reaction time slows with tiredness, poor sleep, alcohol and some medicines.", "थकान, कम नींद, शराब और कुछ दवाओं से प्रतिक्रिया धीमी होती है।")
                showResult(title, "$med ms", t("middle of 5 tries", "5 कोशिशों का बीच का"), Quality.GOOD, note, DoubleArray(0), LabIntent.Kind.REACTION, null)
            }, K.lp(h = dp(56)))
            buttons.addView(K.secondary(activity, t("Start again", "फिर से शुरू"), height = 52) { restart() }, K.lp(h = dp(52), top = dp(12)))
        }
        circle.setOnTouchListener { _, ev ->
            if (ev.actionMasked != android.view.MotionEvent.ACTION_DOWN) return@setOnTouchListener true
            when (phase) {
                "start", "early" -> arm()
                "wait" -> { main.removeCallbacks(goGreen); phase = "early"; paint() }
                "go" -> {
                    val ms = (System.nanoTime() - greenAt) / 1_000_000
                    results += ms
                    it_haptic(circle)
                    if (results.size >= 5) finished() else arm()
                }
            }
            true
        }
        paint()
        stopRun = { phase = "done"; main.removeCallbacks(goGreen) }
    }

    private fun it_haptic(v: View) { v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY) }

    // --- near vision ---------------------------------------------------------------------

    private fun runVision() {
        val title = t("Near vision", "पास की नज़र")
        val results = mutableListOf<Pair<String, Double?>>()
        onBusy(true, t("Lab agent: running the eye check", "लैब एजेंट: आँख की जाँच"))
        fun runEye(eye: Int) {
            val test = VisionTest()
            val eyeName = if (eye == 0) t("Right eye", "दाहिनी आँख") else t("Left eye", "बाईं आँख")
            val cover = if (eye == 0) t("Cover your LEFT eye", "बाईं आँख ढकें") else t("Cover your RIGHT eye", "दाहिनी आँख ढकें")
            onMenu = false
            titleView.text = "$title · $eyeName"
            content.removeAllViews()
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val root = LinearLayout(activity)
            root.orientation = LinearLayout.VERTICAL
            root.setGravity(Gravity.CENTER_HORIZONTAL)
            root.setPadding(dp(16), dp(12), dp(16), dp(16))
            val head = TextView(activity)
            head.text = cover
            head.textSize = 18f
            head.setTextColor(Ui.NAVY)
            head.gravity = Gravity.CENTER
            root.addView(head)
            val sub = TextView(activity)
            sub.textSize = 14f
            sub.setTextColor(Ui.MUTED)
            sub.gravity = Gravity.CENTER
            root.addView(sub)
            val e = TumblingE(activity)
            root.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(240)))
            val pxPerMm = activity.resources.displayMetrics.xdpi / 25.4f
            fun show() {
                e.dir = test.current
                e.sizePx = (VisionTest.letterMm(test.level, 400.0) * pxPerMm).toFloat()
                e.invalidate()
                sub.text = t("Phone at 40 cm · line ${VisionTest.snellen(test.level)} · letter ${test.shown + 1} of 5",
                    "फ़ोन 40 सेमी दूर · लाइन ${VisionTest.snellen(test.level)} · अक्षर ${test.shown + 1}/5")
            }
            fun answer(d: VisionTest.Dir?) {
                test.answer(d)
                if (test.finished) {
                    results += eyeName to test.best
                    if (eye == 0) runEye(1) else visionResult(title, results)
                } else show()
            }
            val pad = LinearLayout(activity)
            pad.orientation = LinearLayout.VERTICAL
            pad.setGravity(Gravity.CENTER_HORIZONTAL)
            fun arrow(label: String, d: VisionTest.Dir?): View {
                if (d != null) {
                    val b = Icons.box(activity, Ic.BACK, Color.WHITE, 30, 64, Ui.rounded(Ui.NAVY, 32, activity))
                    (b.getChildAt(0)).rotation = when (d) { VisionTest.Dir.LEFT -> 0f; VisionTest.Dir.UP -> 90f; VisionTest.Dir.RIGHT -> 180f; VisionTest.Dir.DOWN -> 270f }
                    b.setOnClickListener { answer(d) }
                    b.contentDescription = label
                    Fx.pressable(b)
                    return b
                }
                val b = TextView(activity)
                b.text = label
                b.textSize = 16f
                b.gravity = Gravity.CENTER
                b.setTextColor(Ui.MUTED)
                b.background = Ui.rounded(Color.WHITE, 26, activity, Ui.MUTED)
                b.setOnClickListener { answer(d) }
                b.contentDescription = label
                return b
            }
            val sz = dp(64)
            val r1 = LinearLayout(activity); r1.setGravity(Gravity.CENTER)
            r1.addView(arrow(t("Up", "ऊपर"), VisionTest.Dir.UP), LinearLayout.LayoutParams(sz, sz))
            val r2 = LinearLayout(activity); r2.setGravity(Gravity.CENTER)
            r2.addView(arrow(t("Left", "बाएँ"), VisionTest.Dir.LEFT), LinearLayout.LayoutParams(sz, sz).apply { marginEnd = sz })
            r2.addView(arrow(t("Right", "दाएँ"), VisionTest.Dir.RIGHT), LinearLayout.LayoutParams(sz, sz))
            val r3 = LinearLayout(activity); r3.setGravity(Gravity.CENTER)
            r3.addView(arrow(t("Down", "नीचे"), VisionTest.Dir.DOWN), LinearLayout.LayoutParams(sz, sz))
            pad.addView(r1); pad.addView(r2); pad.addView(r3)
            val cant = arrow(t("Can't see", "नहीं दिख रहा"), null)
            pad.addView(cant, LinearLayout.LayoutParams(dp(200), dp(48)).apply { topMargin = dp(14) })
            root.addView(pad)
            val sv = ScrollView(activity)
            sv.addView(root)
            content.addView(sv)
            show()
        }
        stopRun = { }
        runEye(0)
    }

    private fun visionResult(title: String, results: List<Pair<String, Double?>>) {
        stopRun = null
        stop()
        val lines = results.map { (eye, best) -> eye + ": " + (best?.let { VisionTest.snellen(it) } ?: t("couldn't read the biggest line", "सबसे बड़ी लाइन नहीं पढ़ी")) }
        val text = lines.joinToString("\n")
        val worst = results.mapNotNull { it.second }.maxOrNull()
        LabStore.add(activity, "near_vision", worst ?: 1.0, results.joinToString(", ") { (e, b) -> "${e.take(1)} ${b?.let { VisionTest.snellen(it) } ?: "-"}" })
        val bestVals = results.map { it.second ?: 1.1 }
        val uneven = bestVals.size == 2 && Math.abs(bestVals[0] - bestVals[1]) >= 0.2
        val note = buildString {
            append(t("6/6 is the smallest line, as at an eye clinic; bigger second numbers mean bigger letters were needed. This is a near-vision screen at 40 cm, not a full eye test.",
                "6/6 सबसे छोटी लाइन है; दूसरा नंबर बड़ा होने का मतलब बड़े अक्षर चाहिए थे। यह 40 सेमी पर पास की नज़र की जाँच है, पूरी आँखों की जाँच नहीं।"))
            if ((worst ?: 1.1) >= 0.3 || results.any { it.second == null } || uneven)
                append("\n\n" + t("Reading small print looks harder for at least one eye, or the eyes differ. An eye check (and reading glasses, if needed) is worth it.",
                    "कम से कम एक आँख से छोटा पढ़ना मुश्किल लग रहा है या दोनों आँखों में फ़र्क है। आँखों की जाँच करवाना ठीक रहेगा।"))
        }
        showResult(title, text, null, Quality.GOOD, note, DoubleArray(0), LabIntent.Kind.NEAR_VISION,
            t("My phone near-vision check showed: ${lines.joinToString("; ")}. What should I do?", "फ़ोन की नज़र जाँच में आया: ${lines.joinToString("; ")}। मुझे क्या करना चाहिए?"))
    }

    // --- result page -----------------------------------------------------------------------

    private fun showResult(title: String, value: String?, unit: String?, quality: Quality, note: String,
                           wave: DoubleArray, again: LabIntent.Kind, ask: String?) {
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onBusy(false, "")
        page(title) { c ->
            val hero = c.card(color = Color.WHITE)
            val v = hero.text(value ?: t("No reading", "रीडिंग नहीं"), if (value != null && value.length < 16) 44f else 22f, bold = false, color = Ui.NAVY)
            v.gravity = Gravity.CENTER
            if (unit != null) hero.muted(unit).gravity = Gravity.CENTER
            if (value != null && again in setOf(LabIntent.Kind.FINGER_PULSE, LabIntent.Kind.FACE_PULSE, LabIntent.Kind.BREATHING)) {
                val q = hero.text(when (quality) {
                    Quality.GOOD -> t("Signal: good", "सिग्नल: अच्छा")
                    Quality.FAIR -> t("Signal: fair, take it as a rough guide", "सिग्नल: ठीक-ठाक, मोटा अंदाज़ा मानें")
                    Quality.POOR -> t("Signal: poor", "सिग्नल: कमज़ोर")
                }, 14f, color = if (quality == Quality.GOOD) Ui.ACCENT else 0xFF9A5B00.toInt())
                q.gravity = Gravity.CENTER
            }
            if (wave.size > 10) {
                val w = WaveView(activity)
                w.values = Range01.scale(if (wave.size > 300) wave.copyOfRange(wave.size - 300, wave.size) else wave)
                w.progress = 1f
                hero.add(w, 10).layoutParams.height = dp(110)
            }
            c.text(note, 16f)
            if (value != null) c.muted(t("Saved on this phone only.", "सिर्फ़ इसी फ़ोन में सेव।"))
            disclaimer(c)
            if (ask != null) c.button(t("Ask Healix about this", "Healix से इसके बारे में पूछें")) { onClose(); onAsk(ask) }
            c.button(t("Check again", "फिर से जाँचें"), primary = ask == null) { showIntro(again) }
            c.button(t("Back to health checks", "जाँचों पर वापस"), primary = false) { showMenu() }
        }
    }

    companion object {
        const val REQUEST_CAMERA = 44
    }
}

/** A live line graph of the signal, with a progress bar along the bottom. */
class WaveView(context: Context) : View(context) {
    var values = DoubleArray(0)
    var progress = 0f
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * d; color = Ui.SAFFRON; strokeJoin = Paint.Join.ROUND }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFEEF2FA.toInt() }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.ACCENT }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val r = 16 * d
        canvas.drawRoundRect(0f, 0f, w, h, r, r, bg)
        val v = values
        if (v.size > 1) {
            path.reset()
            val top = 12 * d; val bottom = h - 18 * d
            for (i in v.indices) {
                val x = 10 * d + (w - 20 * d) * i / (v.size - 1)
                val y = bottom - (bottom - top) * v[i].toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, line)
        }
        if (progress > 0f) canvas.drawRoundRect(10 * d, h - 8 * d, 10 * d + (w - 20 * d) * progress, h - 4 * d, 2 * d, 2 * d, bar)
    }
}

/** A soft ring over the front-camera preview, where the face should be. */
class RingView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4 * d; color = Ui.SAFFRON }
    override fun onDraw(canvas: Canvas) {
        canvas.drawCircle(width / 2f, height / 2f, Math.min(width, height) / 2f - 4 * d, p)
    }
}

/** The tumbling E: a 5 by 5 grid letter whose arms point in [dir]. */
class TumblingE(context: Context) : View(context) {
    var dir = VisionTest.Dir.RIGHT
    var sizePx = 100f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    override fun onDraw(canvas: Canvas) {
        val s = sizePx.coerceAtLeast(2f)
        val u = s / 5
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.rotate(when (dir) { VisionTest.Dir.RIGHT -> 0f; VisionTest.Dir.DOWN -> 90f; VisionTest.Dir.LEFT -> 180f; VisionTest.Dir.UP -> 270f })
        val x0 = -s / 2; val y0 = -s / 2
        canvas.drawRect(x0, y0, x0 + u, y0 + s, p)                 // the spine
        for (row in intArrayOf(0, 2, 4)) canvas.drawRect(x0, y0 + row * u, x0 + s, y0 + (row + 1) * u, p)   // three arms
        canvas.restore()
    }
}

/** A countdown ring: a grey track and a teal arc that empties clockwise from the top. */
class RingTimer(context: Context) : View(context) {
    var fraction = 1f
        set(v) { field = v; invalidate() }
    private var anim: android.animation.ValueAnimator? = null
    /** Glides to [f] instead of jumping, so the ring empties smoothly. */
    fun animateTo(f: Float) {
        anim?.cancel()
        val a = android.animation.ValueAnimator.ofFloat(fraction, f)
        a.duration = 180
        a.addUpdateListener { fraction = it.animatedValue as Float }
        a.start()
        anim = a
    }
    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 14 * d; color = 0xFFE6ECF4.toInt() }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 14 * d; color = Fx.TEAL; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(c: Canvas) {
        val m = 8 * d
        val r = android.graphics.RectF(m, m, width - m, height - m)
        c.drawArc(r, 0f, 360f, false, track)
        if (fraction > 0f) c.drawArc(r, -90f, 360f * fraction, false, arc)
    }
}

/** "Sway right now": two rings and a dot that moves with the phone. */
class SwayTarget(context: Context) : View(context) {
    private var dx = 0f
    private var dy = 0f
    private val d = resources.displayMetrics.density
    private val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; color = 0xFFCBD6E4.toInt() }
    private val innerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Fx.GOOD_BG }
    private val innerLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; color = 0xFF9FD9C8.toInt() }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Fx.TEAL }
    fun move(x: Float, y: Float) { dx = x.coerceIn(-1f, 1f); dy = y.coerceIn(-1f, 1f); invalidate() }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(width, height) / 2f - d
        c.drawCircle(cx, cy, r, outer)
        c.drawCircle(cx, cy, r - 16 * d, innerFill); c.drawCircle(cx, cy, r - 16 * d, innerLine)
        c.drawCircle(cx + dx * (r - 6 * d), cy + dy * (r - 6 * d), 5 * d, dot)
    }
}
