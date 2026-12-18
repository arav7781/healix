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

    init {
        if (inline) buildInline() else buildPage()
    }

    private fun buildInline() {
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.CENTER_VERTICAL)
        val badge = TextView(activity)
        badge.text = "🩺"
        badge.textSize = 18f
        badge.gravity = Gravity.CENTER
        badge.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFFE0E7FF.toInt(), 0xFFCCFBF1.toInt()))
            .apply { setShape(GradientDrawable.OVAL) }
        head.addView(badge, LinearLayout.LayoutParams(dp(36), dp(36)))
        titleView.textSize = 17f
        titleView.setTextColor(0xFF0F1222.toInt())
        titleView.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        titleView.setPadding(dp(10), 0, 0, 0)
        head.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = TextView(activity)
        close.text = "✕"
        close.textSize = 16f
        close.setTextColor(0xFF6B7080.toInt())
        close.gravity = Gravity.CENTER
        close.contentDescription = "Close the health check"
        close.setOnClickListener { stop(); onClose() }
        head.addView(close, LinearLayout.LayoutParams(dp(36), dp(36)))
        col.addView(head)
        col.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        view.addView(col)
    }

    private fun buildPage() {
        view.setBackgroundColor(0xFFFFF8F0.toInt())
        view.isClickable = true
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setGravity(Gravity.CENTER_VERTICAL)
        bar.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFF061436.toInt(), 0xFF0B2A5B.toInt()))
        bar.setPadding(dp(6), dp(6), dp(12), dp(6))
        val back = TextView(activity)
        back.text = "←"
        back.textSize = 26f
        back.setTextColor(Color.WHITE)
        back.gravity = Gravity.CENTER
        back.contentDescription = "Back"
        back.setOnClickListener { back() }
        bar.addView(back, LinearLayout.LayoutParams(dp(52), dp(52)))
        titleView.textSize = 20f
        titleView.setTextColor(Color.WHITE)
        titleView.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        bar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val badge = TextView(activity)
        badge.text = "🩺 Lab agent"
        badge.textSize = 12f
        badge.setTextColor(Color.WHITE)
        badge.background = Ui.rounded(0x33FFFFFF, 14, activity)
        badge.setPadding(dp(10), dp(5), dp(10), dp(5))
        bar.addView(badge)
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

    private var onMenu = false

    private fun page(title: String, build: (Column) -> Unit) {
        onMenu = false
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

    private class Check(val kind: LabIntent.Kind, val key: String, val emoji: String, val title: String, val titleHi: String,
                        val how: String, val howHi: String, val sensor: String)

    private val checks = listOf(
        Check(LabIntent.Kind.FINGER_PULSE, "pulse_finger", "❤", "Heart rate · fingertip", "दिल की धड़कन · उँगली",
            "Fingertip on the back camera and flash, 30 seconds.", "पीछे के कैमरा और फ़्लैश पर उँगली, 30 सेकंड।", "Camera + flash"),
        Check(LabIntent.Kind.FACE_PULSE, "pulse_face", "🙂", "Heart rate · face (experimental)", "दिल की धड़कन · चेहरा (प्रयोग)",
            "Tiny colour changes in your face skin, front camera, 30 seconds.", "चेहरे की त्वचा के रंग में बारीक बदलाव, सामने का कैमरा, 30 सेकंड।", "Front camera"),
        Check(LabIntent.Kind.BREATHING, "breathing", "🌬", "Breathing rate", "साँस की रफ़्तार",
            "Lie down with the phone on your chest, 60 seconds.", "लेटकर फ़ोन छाती पर रखें, 60 सेकंड।", "Motion sensor"),
        Check(LabIntent.Kind.SIT_TO_STAND, "sit_to_stand", "🪑", "Leg strength · 5 chair stands", "पैरों की ताक़त · 5 बार उठना-बैठना",
            "Stand up from a chair 5 times, phone held to your chest.", "फ़ोन छाती से लगाकर कुर्सी से 5 बार उठें-बैठें।", "Motion sensor"),
        Check(LabIntent.Kind.NEAR_VISION, "near_vision", "👁", "Near vision", "पास की नज़र",
            "Which way the E points, each eye, phone at 40 cm.", "E किस तरफ़ है, हर आँख से, फ़ोन 40 सेमी दूर।", "Screen"),
    )

    private fun showMenu() {
        page(t("Health checks", "स्वास्थ्य जाँच")) { c ->
            c.text(t("Free checks with your phone's own sensors. No lab visit, no internet, nothing leaves your phone.",
                "फ़ोन के अपने सेंसर से मुफ़्त जाँच। न लैब, न इंटरनेट, कुछ भी फ़ोन से बाहर नहीं जाता।"), 16f)
            disclaimer(c)
            checks.forEach { ch ->
                val card = c.card(color = Color.WHITE)
                val row = card.text("${ch.emoji}  ${t(ch.title, ch.titleHi)}", 18f, bold = true, color = Ui.NAVY)
                row.setPadding(0, dp(2), 0, 0)
                card.muted(t(ch.how, ch.howHi) + "  ·  " + ch.sensor)
                val last = LabStore.last(activity, ch.key)
                if (last != null) {
                    val day = SimpleDateFormat("d MMM", Locale.US).format(Date(last.at))
                    card.text(t("Last: ", "पिछली बार: ") + last.text + " · " + day, 14f, color = Ui.ACCENT)
                }
                card.target.setOnClickListener { showIntro(ch.kind) }
            }
            val road = c.card(t("Coming later, after clinical testing", "बाद में, क्लिनिकल जाँच के बाद"), color = 0xFFEEF2FA.toInt())
            road.text(t("Oxygen level (SpO2), heart rhythm (AFib) check, hearing check, anaemia from a nail photo, cough check.",
                "ऑक्सीजन (SpO2), दिल की लय (AFib), सुनने की जाँच, नाख़ून की फ़ोटो से ख़ून की कमी, खाँसी की जाँच।"), 15f)
            road.muted(t("These say something about illness, so they need clinical studies and approval as medical device software (CDSCO in India, FDA in the US) before Healix can offer them. Phone-camera oxygen readings in studies are still too far off for medical use.",
                "ये बीमारी के बारे में बताते हैं, इसलिए Healix में आने से पहले इन्हें क्लिनिकल अध्ययन और मेडिकल डिवाइस सॉफ़्टवेयर की मंज़ूरी चाहिए (भारत में CDSCO, अमेरिका में FDA)।"))
        }
        onMenu = true
    }

    // --- instructions ----------------------------------------------------------

    private fun showIntro(kind: LabIntent.Kind) {
        if (kind == LabIntent.Kind.MENU) { showMenu(); return }
        val ch = checks.first { it.kind == kind }
        page(t(ch.title, ch.titleHi)) { c ->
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

    /** Big number, status line, live wave and progress, plus a Stop button. */
    private inner class RunView(title: String, withPreview: Boolean) {
        val root = LinearLayout(activity)
        val big = TextView(activity)
        val status = TextView(activity)
        val wave = WaveView(activity)
        var preview: TextureView? = null

        init {
            onMenu = false
            titleView.text = title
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
            big.textSize = 56f
            big.setTextColor(Ui.NAVY)
            big.gravity = Gravity.CENTER
            big.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            root.addView(big)
            status.textSize = 17f
            status.setTextColor(Ui.TEXT)
            status.gravity = Gravity.CENTER
            status.setPadding(dp(8), dp(6), dp(8), dp(12))
            root.addView(status)
            root.addView(wave, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)))
            val stopB = TextView(activity)
            stopB.text = t("Stop", "रोकें")
            stopB.textSize = 17f
            stopB.gravity = Gravity.CENTER
            stopB.setTextColor(Ui.DANGER)
            stopB.background = Ui.rounded(Color.WHITE, 26, activity, Ui.DANGER)
            stopB.setOnClickListener { stop(); showMenu() }
            root.addView(stopB, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(20) })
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
            fun arrow(label: String, d: VisionTest.Dir?): TextView {
                val b = TextView(activity)
                b.text = label
                b.textSize = if (d == null) 16f else 28f
                b.gravity = Gravity.CENTER
                b.setTextColor(if (d == null) Ui.MUTED else Color.WHITE)
                b.background = if (d == null) Ui.rounded(Color.WHITE, 26, activity, Ui.MUTED) else Ui.rounded(Ui.NAVY, 30, activity)
                b.setOnClickListener { answer(d) }
                b.contentDescription = label
                return b
            }
            val sz = dp(64)
            val r1 = LinearLayout(activity); r1.setGravity(Gravity.CENTER)
            r1.addView(arrow("↑", VisionTest.Dir.UP), LinearLayout.LayoutParams(sz, sz))
            val r2 = LinearLayout(activity); r2.setGravity(Gravity.CENTER)
            r2.addView(arrow("←", VisionTest.Dir.LEFT), LinearLayout.LayoutParams(sz, sz).apply { marginEnd = sz })
            r2.addView(arrow("→", VisionTest.Dir.RIGHT), LinearLayout.LayoutParams(sz, sz))
            val r3 = LinearLayout(activity); r3.setGravity(Gravity.CENTER)
            r3.addView(arrow("↓", VisionTest.Dir.DOWN), LinearLayout.LayoutParams(sz, sz))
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
            if (value != null && again != LabIntent.Kind.NEAR_VISION && again != LabIntent.Kind.SIT_TO_STAND) {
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
