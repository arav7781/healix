package com.sahayak.health.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.sahayak.health.app.AppPrefs
import com.sahayak.health.app.Background
import com.sahayak.health.app.EngineHolder
import com.sahayak.health.app.FitnessStore
import com.sahayak.health.app.ModelFiles
import com.sahayak.health.app.Prepared
import com.sahayak.health.app.Skills
import com.sahayak.health.app.TrainingLog
import com.sahayak.health.app.Voice
import com.sahayak.health.core.ActivityQuestion
import com.sahayak.health.core.Exercises
import com.sahayak.health.core.GateDecision
import com.sahayak.health.core.HealthGuide
import com.sahayak.health.core.LabIntent
import com.sahayak.health.core.Lang
import com.sahayak.health.core.MedicineGuide
import com.sahayak.health.core.Orchestrator
import com.sahayak.health.core.PromptBuilder
import com.sahayak.health.core.RedFlags
import com.sahayak.health.core.SpokenAnswer
import com.sahayak.health.core.SymptomCheck
import com.sahayak.health.core.Turn
import com.sahayak.health.core.WorkoutEntry
import com.sahayak.health.core.WorkoutParser
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * The assistant's home, in the style of a clean chat app: a slim top bar (name,
 * model, live orb, SOS, settings), the conversation, and a composer with a "+" for
 * the camera workout, health checks and more. Each answer shows the agents that
 * worked on it as a small, expandable line, and streams in smoothly while Healix
 * speaks it sentence by sentence. The model proposes; Kotlin checks and acts.
 */
class ChatScreen(
    private val activity: Activity,
    private val openSettings: () -> Unit,
    private val openLab: (LabIntent.Kind, Boolean) -> Unit,
    private val openWorkout: (String, Boolean) -> Unit,
) : Screen, Voice.Listener {
    private val skills = Skills(activity)
    private val main = Handler(Looper.getMainLooper())
    private val frame = FrameLayout(activity)
    private val root = LinearLayout(activity)
    private val orb = OrbView(activity)
    private val modelPill = TextView(activity)
    /** A step that opens another app, waiting until Healix is on screen again. */
    private var deferred: (() -> Unit)? = null
    private val caption = TextView(activity)
    private val scroll = ScrollView(activity)
    private val list = LinearLayout(activity)
    private val input = EditText(activity)
    private val actionButton = FrameLayout(activity)
    private val actionIcon by lazy { IconView(activity, Ic.MIC, Color.WHITE).also { actionButton.addView(it, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)) } }
    private val plusButton = FrameLayout(activity)
    val voice = Voice(activity, this)

    private var pendingAfterPermission: String? = null
    private var pendingAfterLoad: String? = null
    private var micAfterPermission = false
    private var lastFromVoice = false
    private var openCard: OpenCard? = null
    private var alertUntil = 0L
    private val history = ArrayList<Turn>()
    private var lastText = ""

    /** A question card that is waiting for a tap or a spoken answer. */
    private inner class OpenCard(val ask: Prepared.Ask, val view: LinearLayout, val buttons: LinearLayout,
                                 val hindi: Boolean, val userText: String, val raw: String)

    override val view: View = frame

    private fun dp(v: Int) = Ui.dp(activity, v)

    private val heroOrb = OrbView(activity)
    private val pulse = PulseRing(activity)
    private var topBar: View? = null
    private var inlineLab: LabScreen? = null
    private var inlineLabBox: View? = null
    private val welcome = ScrollView(activity)
    private val welcomeTitle = TextView(activity)
    private val welcomeSub = TextView(activity)
    private val chatArea = FrameLayout(activity)
    private var started = false
    private var partialView: TextView? = null
    private val sheet = Sheet()

    private var chipCount = 0
    /** Opens the red emergency page (set by the activity). */
    var onSos: (() -> Unit)? = null
    private var lastActionIcon: Ic? = null
    private var outcome: String? = null
    private var outcomeNeedsYou = false
    private var lastSoftScroll = 0L
    private var symptomFlow: SymptomFlow? = null
    init {
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Fx.CANVAS)
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // --- slim top bar ------------------------------------------------------------
        val top = LinearLayout(activity)
        top.orientation = LinearLayout.HORIZONTAL
        top.setGravity(Gravity.CENTER_VERTICAL)
        top.setPadding(dp(20), dp(14), dp(20), dp(14))
        top.setBackgroundColor(Color.WHITE)
        val logo = android.widget.ImageView(activity)
        logo.setImageResource(activity.resources.getIdentifier("healix_mark", "drawable", activity.packageName))
        logo.contentDescription = "Healix logo"
        top.addView(logo, LinearLayout.LayoutParams(dp(32), dp(32)).apply { rightMargin = dp(10) })
        val titles = LinearLayout(activity)
        titles.orientation = LinearLayout.VERTICAL
        val title = TextView(activity)
        title.text = Lang.t(AppPrefs.hindiUi(activity), "Ask Healix", "हीलिक्स से पूछें")
        title.textSize = 18f
        title.setTextColor(INK)
        title.letterSpacing = -0.01f
        title.typeface = Type.heading(activity)
        titles.addView(title)
        modelPill.textSize = 12f
        modelPill.setTextColor(SUB)
        modelPill.maxLines = 1
        modelPill.ellipsize = android.text.TextUtils.TruncateAt.END
        modelPill.contentDescription = "Choose the model"
        modelPill.setOnClickListener { showModelSheet() }
        titles.addView(modelPill)
        caption.textSize = 12.5f
        caption.setTextColor(SUB)
        caption.maxLines = 1
        caption.ellipsize = android.text.TextUtils.TruncateAt.END
        caption.visibility = View.GONE
        titles.addView(caption)
        titles.setOnClickListener { showModelSheet() }
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sos = K.sos(activity, "Emergency help") {
            val open = onSos
            if (open != null) open() else showEmergency(RedFlags.Match("emergency", mentalHealth = false), hindi = false, fromModel = true)
        }
        top.addView(sos)
        root.addView(top)
        root.addView(View(activity).apply { setBackgroundColor(Fx.GLASS_LINE) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(1) / 2 + 1)))
        topBar = top

        // --- the conversation, with a welcome page before it starts -----------------
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(18), dp(6), dp(18), dp(24))
        scroll.addView(list)
        scroll.isVerticalScrollBarEnabled = false
        scroll.isFillViewport = true
        chatArea.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        chatArea.addView(buildWelcome(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(chatArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(inputBar())
        frame.addView(sheet.scrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(sheet.panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        voice.language = AppPrefs.voiceLanguage(activity)
        voice.online = AppPrefs.voiceOnline(activity)
        FitnessStore.startSteps(activity)
        refresh()
    }

    // --- welcome -------------------------------------------------------------------

    private fun buildWelcome(): View {
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18), dp(10), dp(18), dp(24))
        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(6), dp(36), dp(6), dp(8))
        val spark = LogoSpinner(activity)
        spark.running = false
        texts.addView(spark, LinearLayout.LayoutParams(dp(44), dp(44)))
        welcomeTitle.textSize = 32f
        welcomeTitle.setTextColor(INK)
        welcomeTitle.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        welcomeTitle.letterSpacing = -0.02f
        welcomeTitle.setLineSpacing(0f, 1.02f)
        welcomeTitle.setPadding(0, dp(10), 0, 0)
        texts.addView(welcomeTitle)
        welcomeSub.textSize = 16f
        welcomeSub.setTextColor(SUB)
        welcomeSub.setPadding(0, dp(10), 0, 0)
        texts.addView(welcomeSub)
        col.addView(texts)
        Fx.enter(texts, 60)

        col.addView(sectionLabel(Lang.t(AppPrefs.hindiUi(activity), "Try asking", "ऐसे पूछें")), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(20) })
        suggestionGrid(col, listOf(
            Triple(Ic.CROSS, "I've had a fever since yesterday", SYMPTOM_CHIP),
            Triple(Ic.HEART, "Check my heart rate", "check my heart rate"),
            Triple(Ic.PILL, "Can I take paracetamol after food?", "Can I take paracetamol after food?"),
            Triple(Ic.CLOCK, "BP medicine at 9 PM daily", "Remind me to take my BP medicine at 9 PM every day"),
            Triple(Ic.LUNGS, "Meri saans naap do", "meri saans naap do"),
            Triple(Ic.CHART, "How active was I this week?", "How active was I this week?"),
        ))
        val privacy = TextView(activity)
        privacy.text = Lang.t(AppPrefs.hindiUi(activity), "Runs on your phone and works offline", "आपके फ़ोन पर, बिना इंटरनेट")
        privacy.textSize = 13f
        privacy.setTextColor(SUB)
        privacy.gravity = Gravity.CENTER
        privacy.setPadding(0, dp(20), 0, 0)
        col.addView(privacy)
        welcome.addView(col)
        welcome.isVerticalScrollBarEnabled = false
        return welcome
    }

    private fun sectionLabel(text: String): TextView {
        val t = TextView(activity)
        t.text = text.uppercase()
        t.textSize = 12f
        t.letterSpacing = 0.08f
        t.setTextColor(SUB)
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        t.setPadding(dp(4), 0, 0, dp(2))
        return t
    }

    private fun suggestionGrid(col: LinearLayout, ideas: List<Triple<Ic, String, String>>) {
        var row: LinearLayout? = null
        ideas.forEachIndexed { i, (icon, label, command) ->
            if (i % 2 == 0) {
                row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(8) })
            }
            val card = LinearLayout(activity)
            card.orientation = LinearLayout.VERTICAL
            card.minimumHeight = dp(86)
            card.setPadding(dp(14), dp(12), dp(14), dp(12))
            card.background = W.card(activity, 20)
            card.elevation = dp(1).toFloat()
            card.addView(Icons.box(activity, icon, Fx.INDIGO, 20, 38, Ui.rounded(Fx.INFO_BG, 19, activity)), LinearLayout.LayoutParams(dp(38), dp(38)))
            val l = TextView(activity)
            l.text = label
            l.textSize = 15f
            l.setTextColor(INK)
            l.setPadding(0, dp(8), 0, 0)
            card.addView(l)
            card.contentDescription = label
            pressable(card)
            Fx.enter(card, 140L + 45L * (chipCount++))
            card.setOnClickListener {
                when (command) {
                    SYMPTOM_CHIP -> { lastFromVoice = false; startConversation(); userBubble(label); startSymptomCheck(SymptomCheck.Area.FEVER, label) }
                    else -> { lastFromVoice = false; submit(command) }
                }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            if (i % 2 == 0) lp.marginEnd = dp(8)
            row!!.addView(card, lp)
        }
    }


    /** A soft press: shrinks a little under the finger and springs back. */
    private fun pressable(v: View) = Fx.pressable(v)

    /** A slow, small breathing scale, so the screen feels alive without moving much. */
    private fun breathe(v: View) {
        fun cycle(up: Boolean) {
            v.animate().scaleX(if (up) 1.07f else 1f).scaleY(if (up) 1.07f else 1f)
                .setInterpolator(Ui.decelerate(1.4f)).setDuration(1800)
                .withEndAction { if (v.isShown || !v.isAttachedToWindow) cycle(!up) }.start()
        }
        v.post { cycle(true) }
    }

    private fun startConversation() {
        if (started) return
        started = true
        welcome.animate().alpha(0f).translationY(-dp(24).toFloat()).scaleX(0.98f).scaleY(0.98f).setDuration(240)
            .withEndAction { welcome.visibility = View.GONE }.start()
    }

    // --- composer --------------------------------------------------------------------

    private fun inputBar(): View {
        val outer = LinearLayout(activity)
        outer.orientation = LinearLayout.HORIZONTAL
        outer.setGravity(Gravity.BOTTOM)
        outer.setPadding(dp(12), dp(10), dp(12), dp(10))
        outer.setGravity(Gravity.CENTER_VERTICAL)

        plusButton.background = Ui.rounded(Color.WHITE, 24, activity, Fx.GLASS_LINE)
        plusButton.addView(IconView(activity, Ic.PLUS, INK), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        Fx.pressable(plusButton)
        plusButton.contentDescription = "More: live workout camera, health checks, log a workout"
        plusButton.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); showPlusSheet() }
        outer.addView(plusButton, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })

        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setGravity(Gravity.CENTER_VERTICAL)
        bar.background = Ui.rounded(Color.WHITE, 24, activity, Fx.GLASS_LINE)
        bar.minimumHeight = dp(48)
        bar.setPadding(dp(6), dp(2), dp(4), dp(2))
        input.hint = "Ask Healix · हिंदी या English"
        input.textSize = 15f
        input.typeface = Type.body(activity)
        input.setTextColor(INK)
        input.setHintTextColor(SUB)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.maxLines = 5
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        input.setHorizontallyScrolling(false)
        input.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) { onAction(); true } else false
        }
        input.background = null
        input.setPadding(dp(12), dp(9), dp(6), dp(9))
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { paintActionButton() }
        })
        bar.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actionButton.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onAction() }
        Fx.pressable(actionButton)
        val holder = FrameLayout(activity)
        holder.clipChildren = false
        holder.addView(pulse, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        holder.addView(actionButton, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
        bar.clipChildren = false
        outer.clipChildren = false
        bar.addView(holder, LinearLayout.LayoutParams(dp(44), dp(44)))
        outer.addView(bar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        paintActionButton()
        return outer
    }


    private fun paintActionButton() {
        val busy = EngineHolder.busy && EngineHolder.engine != null
        val typing = input.text.toString().isNotBlank()
        val icon = when {
            busy || voice.speaking -> Ic.STOP
            voice.listening -> Ic.MIC
            typing -> Ic.SEND
            else -> Ic.MIC
        }
        actionButton.contentDescription = when {
            busy || voice.speaking -> "Stop"
            typing -> "Send"
            else -> "Speak"
        }
        if (icon != lastActionIcon) {
            lastActionIcon = icon
            actionIcon.icon = icon; actionIcon.invalidate()
            actionButton.scaleX = 0.8f; actionButton.scaleY = 0.8f
            actionButton.animate().scaleX(1f).scaleY(1f).setInterpolator(Ui.overshoot(3f)).setDuration(200).start()
        }
        val g = GradientDrawable()
        g.setShape(GradientDrawable.OVAL)
        g.setColor(when {
            voice.listening -> Fx.RED
            busy || voice.speaking -> Fx.NAVY
            else -> Fx.INDIGO
        })
        actionButton.background = g
        pulse.active = voice.listening
    }

    // --- sheets --------------------------------------------------------------------------

    /** A bottom sheet over a dimmed screen. */
    private inner class Sheet {
        val scrim = View(activity)
        val panel = LinearLayout(activity)
        var showing = false

        init {
            scrim.setBackgroundColor(0x66000000)
            scrim.alpha = 0f
            scrim.visibility = View.GONE
            scrim.setOnClickListener { hide() }
            panel.orientation = LinearLayout.VERTICAL
            panel.background = GradientDrawable().apply {
                setColor(Color.WHITE)
                val r = dp(26).toFloat()
                setCornerRadii(floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f))
            }
            panel.setPadding(dp(18), dp(10), dp(18), dp(22))
            panel.elevation = dp(12).toFloat()
            panel.isClickable = true
            panel.visibility = View.GONE
        }

        fun show(build: (LinearLayout) -> Unit) {
            panel.removeAllViews()
            val grip = View(activity)
            grip.background = Ui.rounded(0x22000000, 3, activity)
            panel.addView(grip, LinearLayout.LayoutParams(dp(38), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12) })
            build(panel)
            showing = true
            scrim.visibility = View.VISIBLE
            panel.visibility = View.VISIBLE
            scrim.animate().alpha(1f).setDuration(200).start()
            panel.post {
                panel.translationY = panel.height.toFloat().coerceAtLeast(dp(300).toFloat())
                panel.animate().translationY(0f).setInterpolator(Fx.spring(0.9f)).setDuration(420).start()
            }
        }

        fun hide() {
            if (!showing) return
            showing = false
            scrim.animate().alpha(0f).setDuration(180).withEndAction { scrim.visibility = View.GONE }.start()
            panel.animate().translationY(panel.height.toFloat()).setDuration(200).withEndAction { panel.visibility = View.GONE }.start()
        }
    }

    private fun sheetTitle(p: LinearLayout, text: String, sub: String? = null) {
        val t = TextView(activity)
        t.text = text
        t.textSize = 20f
        t.setTextColor(INK)
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        p.addView(t)
        if (sub != null) {
            val s = TextView(activity)
            s.text = sub
            s.textSize = 14f
            s.setTextColor(SUB)
            s.setPadding(0, dp(2), 0, dp(6))
            p.addView(s)
        }
    }

    private fun sheetRow(p: LinearLayout, icon: Ic, title: String, sub: String, selected: Boolean = false, onClick: () -> Unit) {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.setGravity(Gravity.CENTER_VERTICAL)
        row.setPadding(dp(12), dp(12), dp(12), dp(12))
        row.background = if (selected) Fx.glass(activity, 18, 0xFFEEF0FF.toInt(), 0x334F46E5) else Fx.glass(activity, 18, FILL)
        row.addView(Icons.box(activity, icon, Fx.INDIGO, 22, 40, Ui.rounded(Fx.INFO_BG, 20, activity)), LinearLayout.LayoutParams(dp(40), dp(40)))
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(10), 0, 0, 0)
        val t = TextView(activity); t.text = title; t.textSize = 16f; t.setTextColor(INK)
        col.addView(t)
        if (sub.isNotEmpty()) { val s = TextView(activity); s.text = sub; s.textSize = 13f; s.setTextColor(SUB); col.addView(s) }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (selected) row.addView(IconView(activity, Ic.CHECK, Fx.GOOD), LinearLayout.LayoutParams(dp(22), dp(22)))
        pressable(row)
        row.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        p.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun showPlusSheet() {
        val hi = AppPrefs.hindiUi(activity)
        sheet.show { p ->
            sheetTitle(p, Lang.t(hi, "Add to chat", "चैट में जोड़ें"))
            sheetRow(p, Ic.CROSS, Lang.t(hi, "Symptom check", "लक्षण जाँच"), Lang.t(hi, "A few questions, then how urgent it is and what to do", "कुछ सवाल, फिर कितना ज़रूरी है और क्या करें")) {
                sheet.hide(); startConversation(); startSymptomCheck(null, "")
            }
            sheetRow(p, Ic.PULSE, Lang.t(hi, "Health checks", "स्वास्थ्य जाँच"), Lang.t(hi, "Heart rate, breathing, walk test, balance and more, right here", "धड़कन, साँस, चलना, संतुलन और भी, यहीं")) {
                sheet.hide(); startConversation(); showLabCard(LabIntent.Kind.MENU, Lang.isHindi(lastText) || hi)
            }
            sheetRow(p, Ic.CAMERA, Lang.t(hi, "Live workout camera", "लाइव कसरत कैमरा"), Lang.t(hi, "Counts your reps out loud. Nothing is recorded.", "दोहराव गिनता है। कुछ रिकॉर्ड नहीं होता।")) {
                sheet.hide(); openWorkout("squats", Lang.isHindi(lastText))
            }
            sheetRow(p, Ic.DUMBBELL, Lang.t(hi, "Log a workout", "कसरत दर्ज करें"), Lang.t(hi, "Type it like \"20 push-ups\" or \"walked 30 min\"", "ऐसे लिखें: \"20 पुश-अप\" या \"30 मिनट टहला\"")) {
                sheet.hide(); input.setText("I did "); input.setSelection(input.text.length); input.requestFocus()
                (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .showSoftInput(input, 0)
            }
        }
    }

    private fun showModelSheet() {
        val files = ModelFiles.list(activity)
        val current = EngineHolder.loadInfo?.fileName
        sheet.show { p ->
            sheetTitle(p, "Model", "Runs on this phone. Bigger models answer better but start slower.")
            if (files.isEmpty()) {
                val t = TextView(activity)
                t.text = "No model yet. Open Settings, then Setup, to add a .gguf file."
                t.textSize = 15f; t.setTextColor(INK); t.setPadding(0, dp(8), 0, dp(8))
                p.addView(t)
            }
            for (f in files) {
                val bundled = f.name == ModelFiles.BUNDLED_FILE
                val sel = current == f.name || (current == null && ModelFiles.preferred(activity)?.name == f.name)
                sheetRow(p, if (bundled) Ic.SHIELD else Ic.SPARK, ModelFiles.label(f), if (bundled) "Built into the app" else "In Healix's models folder", sel) {
                    sheet.hide(); pickModel(f)
                }
            }
            sheetRow(p, Ic.PLUS, "Add a model file", "Pick a .gguf from Downloads") { sheet.hide(); openSettings() }
        }
    }

    private fun pickModel(f: File) {
        AppPrefs.setModelName(activity, f.name)
        if (EngineHolder.loadInfo?.fileName == f.name && EngineHolder.engine != null) return
        if (EngineHolder.busy) { toastLine("Healix is busy. Try again in a moment."); return }
        EngineHolder.load(activity, f, EngineHolder.threads)
        refresh()
    }

    private fun toastLine(s: String) = android.widget.Toast.makeText(activity, s, android.widget.Toast.LENGTH_SHORT).show()

    private fun askSteps() {
        if (!FitnessStore.stepPermission(activity) && android.os.Build.VERSION.SDK_INT >= 29) {
            activity.requestPermissions(arrayOf(FitnessStore.STEP_PERMISSION), REQUEST_STEPS)
        }
    }

    fun onStepsPermission(granted: Boolean) { if (granted) FitnessStore.startSteps(activity) }

    fun onBack(): Boolean {
        if (sheet.showing) { sheet.hide(); return true }
        inlineLab?.let { if (it.isRunning) { it.back(); return true } }
        return false
    }

    // --- state on screen ----------------------------------------------------------

    override fun refresh() {
        paintActionButton()
        val pct = EngineHolder.loadPercent
        orb.progress = maxOf(pct, 0)
        heroOrb.progress = maxOf(pct, 0)
        updateOrb()
        val model = EngineHolder.loadInfo?.let { File(it.fileName) }?.let { prettyModel(it.name) }
            ?: ModelFiles.preferred(activity)?.let { prettyModel(ModelFiles.displayName(it)) }
        modelPill.text = (model ?: "No model") + "  ▾"
        if (!voice.listening && !voice.speaking && EngineHolder.engine != null && pendingAfterLoad != null && !EngineHolder.busy) {
            val text = pendingAfterLoad!!
            pendingAfterLoad = null
            handle(text)
        }
    }

    private fun prettyModel(name: String): String {
        if (name == ModelFiles.BUNDLED_FILE) return "Built-in model"
        return name.removeSuffix(".gguf").replace('-', ' ').replace('_', ' ').take(32)
    }

    private fun updateOrb() {
        orb.mode = when {
            System.currentTimeMillis() < alertUntil -> OrbView.Mode.ALERT
            voice.listening -> OrbView.Mode.LISTENING
            voice.speaking -> OrbView.Mode.SPEAKING
            EngineHolder.loadPercent >= 0 -> OrbView.Mode.LOADING
            EngineHolder.busy -> OrbView.Mode.THINKING
            else -> OrbView.Mode.IDLE
        }
        heroOrb.mode = orb.mode
        if (welcomeTitle.text.toString() != greeting()) { welcomeTitle.text = greeting(); Fx.gradientText(welcomeTitle, INK, Fx.INDIGO) }
        when (orb.mode) {
            OrbView.Mode.LISTENING -> setCaption("Listening…", "Speak now · अब बोलिए")
            OrbView.Mode.LOADING -> setCaption("Getting ready… ${EngineHolder.loadPercent}%", "Getting ready… ${EngineHolder.loadPercent}%")
            OrbView.Mode.THINKING -> setCaption("Thinking…", "")
            OrbView.Mode.SPEAKING -> setCaption("Speaking · tap ■ to stop", "")
            OrbView.Mode.ALERT -> {}
            else -> if (EngineHolder.engine == null && EngineHolder.loadPercent < 0) {
                setCaption("", "Add a model to begin: tap the model name above")
            } else setCaption("", "Ask about medicines, symptoms, fitness or a quick health check. Type or tap the mic.")
        }
    }

    /** [status] replaces the model name for a moment; [hint] goes under the greeting before the chat starts. */
    private fun setCaption(status: String, hint: String) {
        if (status.isEmpty()) {
            if (caption.visibility != View.GONE) { caption.visibility = View.GONE; modelPill.visibility = View.VISIBLE }
        } else {
            modelPill.visibility = View.GONE
            caption.visibility = View.VISIBLE
            if (caption.text.toString() != status) {
                caption.text = status
                caption.alpha = 0f
                caption.animate().alpha(1f).setDuration(180).start()
            }
        }
        if (hint.isNotEmpty()) welcomeSub.text = hint
    }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 4..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Namaste"
        } + ".\nHow can I help today?"
    }

    // --- input ---------------------------------------------------------------------

    private fun onAction() {
        when {
            EngineHolder.busy && EngineHolder.engine != null -> { EngineHolder.stop(); voice.stopSpeaking() }
            voice.speaking && input.text.isBlank() -> { voice.stopSpeaking(); updateOrb(); paintActionButton() }
            input.text.toString().isNotBlank() -> {
                lastFromVoice = false
                val text = input.text.toString().trim()
                input.setText("")
                submit(text)
            }
            voice.listening -> voice.stopListening()
            else -> startListening()
        }
    }

    private fun onOrbTap() {
        when {
            voice.speaking -> { voice.stopSpeaking(); updateOrb() }
            voice.listening -> voice.stopListening()
            EngineHolder.busy && EngineHolder.engine != null -> EngineHolder.stop()
            else -> startListening()
        }
        orb.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).withEndAction {
            orb.animate().scaleX(1f).scaleY(1f).setInterpolator(Ui.overshoot(3f)).setDuration(260).start()
        }.start()
    }

    private fun startListening() {
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micAfterPermission = true
            activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        voice.language = AppPrefs.voiceLanguage(activity)
        voice.online = AppPrefs.voiceOnline(activity)
        voice.listen()
    }

    fun onMicPermission(granted: Boolean) {
        if (!micAfterPermission) return
        micAfterPermission = false
        if (granted) startListening()
        else botBubble("Without the microphone I can't hear you. You can still type, or allow it later in the phone's Settings.")
    }

    // Voice.Listener
    override fun onListening() {
        updateOrb(); paintActionButton()
        if (started) {
            removePartial()
            val t = TextView(activity)
            t.text = "…"
            t.textSize = 17f
            t.setTextColor(SUB)
            t.background = userBubbleBg(0x80F0EEE9.toInt())
            t.setPadding(dp(16), dp(10), dp(16), dp(10))
            addAnimated(t, mine = true)
            partialView = t
        }
    }

    private fun removePartial() {
        partialView?.let { list.removeView(it) }
        partialView = null
    }

    override fun onLevel(level: Float) { orb.setLevel(level); pulse.level = level }

    override fun onPartial(text: String) {
        val p = partialView
        if (p != null) { p.text = text; scrollDown() } else welcomeSub.text = text
    }

    override fun onHeard(text: String) {
        removePartial()
        updateOrb(); paintActionButton()
        lastFromVoice = true
        submit(text)
    }

    override fun onListenError(message: String) {
        removePartial()
        updateOrb(); paintActionButton()
        if (started) botBubble(message) else welcomeSub.text = message
    }

    override fun onSpeakStart() { updateOrb(); paintActionButton() }

    override fun onVoiceHelp(message: String, settingsAction: String, buttonLabel: String) {
        startConversation()
        val box = card(0xFFFFF5EB.toInt())
        val c = Column(activity, box)
        c.text(message, 15f)
        c.button(buttonLabel, primary = false) {
            try { activity.startActivity(Intent(settingsAction)) } catch (t: Throwable) {
                try { activity.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) } catch (_: Throwable) {}
            }
        }
        addAnimated(box, mine = false, full = true)
    }

    override fun onVoiceOffer(message: String, tried: String) {
        removePartial()
        updateOrb(); paintActionButton()
        startConversation()
        val box = card(0xFFF4F7FB.toInt())
        val c = Column(activity, box)
        c.text("Voice typing", 17f, bold = true)
        c.text(message, 15f)
        c.button("Use Google voice typing (online)") {
            AppPrefs.setVoiceOnline(activity, true)
            voice.online = true
            startListening()
        }
        c.button("Open speech settings to download offline pack", primary = false) {
            val tries = listOf("com.google.android.googlequicksearchbox.action.VOICE_SEARCH_SETTINGS",
                android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS, android.provider.Settings.ACTION_SETTINGS)
            for (a in tries) { try { activity.startActivity(Intent(a)); break } catch (_: Throwable) {} }
        }
        c.muted("Tried: $tried. You can switch back to offline-only in Settings.")
        addAnimated(box, mine = false, full = true)
    }

    override fun onSystemVoice(intent: Intent) {
        try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, REQUEST_SYSTEM_VOICE)
        } catch (t: Throwable) {
            botBubble("This phone has no voice typing I can open. You can still type.")
        }
    }

    /** The phone's own voice typing pop-up came back. */
    fun onSystemVoiceResult(data: Intent?) {
        val heard = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        updateOrb(); paintActionButton()
        if (!heard.isNullOrEmpty()) { lastFromVoice = true; submit(heard) }
    }

    override fun onSpeakDone() {
        updateOrb(); paintActionButton()
        if (openCard != null && lastFromVoice && AppPrefs.handsFree(activity)) startListening()
    }

    private fun canSpeak() = AppPrefs.speak(activity) && Background.visible

    private fun say(text: String, hindi: Boolean) {
        if (canSpeak()) voice.speak(text, hindi)
    }

    // --- handling one command --------------------------------------------------------

    private fun submit(text: String) {
        startConversation()
        sheet.hide()
        userBubble(text)
        maybeAskNotifications()
        openCard?.let { card -> if (answerCard(card, text)) return }
        handle(text)
    }

    private fun answerCard(card: OpenCard, text: String): Boolean {
        val r = SpokenAnswer.match(text, card.ask.choices.map { it.keywords })
        return when (r) {
            is SpokenAnswer.Result.Pick -> { choose(card, card.ask.choices[r.index].label) { card.ask.choices[r.index].run() }; true }
            SpokenAnswer.Result.No -> { cancelCard(card); true }
            SpokenAnswer.Result.Yes -> {
                val primaries = card.ask.choices.filter { it.primary }
                if (primaries.size == 1 || card.ask.choices.size == 1) {
                    val c = primaries.firstOrNull() ?: card.ask.choices.first()
                    choose(card, c.label) { c.run() }
                } else {
                    val ask = Lang.t(card.hindi, "Which one? Tap a button or say it.", "कौन सा? बटन दबाइए या बोलिए।")
                    botBubble(ask)
                    say(ask, card.hindi)
                }
                true
            }
            SpokenAnswer.Result.Unknown -> { cancelCard(card, quiet = true); false }
        }
    }

    private fun wantsCamera(t: String): Boolean {
        val l = t.lowercase()
        return Exercises.find(l) != null && listOf("camera", "count my", "count reps", "rep count", "gino", "ginti", "गिनो", "गिनती", "कैमरा", "live")
            .any { l.contains(it) }
    }

    private fun handle(text: String) {
        val hindi = Lang.isHindi(text)
        lastText = text
        val steps = AgentSteps()
        steps.start(Orchestrator.Agent.TRIAGE, "Checking for warning signs")
        RedFlags.check(text)?.let { steps.done(Orchestrator.Agent.TRIAGE, "Warning sign"); steps.finish(); showEmergency(it, hindi, fromModel = false); return }
        steps.done(Orchestrator.Agent.TRIAGE, "No warning signs")
        MedicineGuide.answer(text)?.let { a ->
            steps.tool("Medicine guide · " + a.entries.joinToString(", ") { it.name.en }); steps.finish()
            showMedicine(a, hindi)
            return
        }
        LabIntent.match(text)?.let { kind ->
            steps.tool("Lab agent · ${labName(kind)}"); steps.finish()
            if (kind == LabIntent.Kind.MENU) labReply(kind, hindi) else labOffer(kind, hindi)
            return
        }
        LabIntent.unsupported(text)?.let { u ->
            steps.tool("Lab agent · not a phone check"); steps.finish()
            unsupportedReply(u, hindi)
            return
        }
        if (wantsCamera(text)) {
            val ex = Exercises.find(text) ?: "squats"
            steps.tool("Live workout: ${Exercises.label(ex, false)}"); steps.finish()
            main.postDelayed({ openWorkout(ex, hindi) }, 250)
            return
        }
        if (WorkoutParser.isLog(text)) {
            WorkoutParser.parse(text, System.currentTimeMillis())?.let {
                steps.tool("Fitness log"); steps.finish()
                act(text, hindi, skills.logWorkout("", "", text, hindi), "", null); return
            }
        }
        ActivityQuestion.match(text)?.let { period ->
            steps.tool("Activity summary"); steps.finish()
            askSteps()
            act(text, hindi, skills.activity(period, hindi), "", null); return
        }
        SymptomCheck.detect(text)?.let { area ->
            if (!HealthGuide.hasMedicine(text)) {
                steps.tool("Symptom check agent · ${SymptomCheck.areaName(area, false)}"); steps.finish()
                startSymptomCheck(area, text); return
            }
        }
        if (EngineHolder.engine == null) {
            steps.finish()
            if (HealthGuide.isHealthQuestion(text)) {
                // No model yet: the checked guide notes, as they are.
                val f = HealthGuide.find(text)
                if (!f.isEmpty) {
                    val ans = f.notes.take(3).joinToString(" ") { it.text(hindi) }
                    botBubble(ans); say(ans, hindi)
                    f.warningsText(hindi).ifBlank { null }?.let { warningCard(it) }
                    return
                }
            }
            if (EngineHolder.loadPercent >= 0) {
                pendingAfterLoad = text
                botBubble(Lang.t(hindi, "I'm still getting ready. I'll do this as soon as I am.", "मैं अभी तैयार हो रही हूँ। तैयार होते ही यह कर दूँगी।"))
            } else botBubble("The model isn't loaded yet. Tap the model name at the top, or open Settings, then Setup, to add one.")
            return
        }

        val reply = Streamer()
        var spokeAny = false
        val speakStream = AppPrefs.streamVoice(activity)
        Background.begin(Lang.t(hindi, "Working on: \u201c$text\u201d", "काम चल रहा है: \u201c$text\u201d"))
        outcome = null; outcomeNeedsYou = false
        val past = ArrayList(history.takeLast(1))
        EngineHolder.run({ e ->
            Orchestrator(e).run(text, hindi, past, object : Orchestrator.Events {
                override fun agent(a: Orchestrator.Agent, detail: String) { main.post { steps.start(a, detail) } }
                override fun agentDone(a: Orchestrator.Agent, detail: String) { main.post { steps.done(a, detail) } }
                override fun reply(textSoFar: String) { main.post { reply.show(textSoFar) } }
                override fun sentence(s: String) {
                    if (!speakStream) return
                    main.post {
                        if (canSpeak()) { voice.speakChunk(s, hindi || Lang.isHindi(s), first = !spokeAny); spokeAny = true }
                    }
                }
            })
        }) { r ->
            r.onFailure {
                reply.drop()
                val m = Lang.t(hindi, "Something went wrong: ${it.message}", "कुछ गड़बड़ हो गई: ${it.message}")
                botBubble(m); outcome = m
            }
            r.onSuccess { o ->
                when (o) {
                    is Orchestrator.Outcome.Emergency -> { reply.drop(); showEmergency(o.match, hindi, fromModel = false) }
                    is Orchestrator.Outcome.Answer -> {
                        reply.finish(o.text)
                        if (!spokeAny) say(o.text, hindi || Lang.isHindi(o.text))
                        o.warnings?.let { warningCard(it) }
                        if (o.removed > 0) steps.note("Safety removed ${o.removed} sentence(s)")
                        TrainingLog.append(activity, text, o.raw, "answer", PromptBuilder.format.name)
                        remember(text, o.text)
                        outcome = o.text
                        o.stats?.let { details(o.raw, it.tokensPerSecond, it.timeToFirstTokenMs) }
                    }
                    is Orchestrator.Outcome.Proposed -> {
                        reply.drop()
                        details(o.raw, o.stats.tokensPerSecond, o.stats.timeToFirstTokenMs)
                        if (o.decision is GateDecision.Block) TrainingLog.append(activity, text, o.raw, "blocked", PromptBuilder.format.name)
                        else TrainingLog.append(activity, text, o.raw, "approved", PromptBuilder.format.name)
                        act(text, hindi, skills.prepare(o.decision, text, hindi), o.raw, steps)
                    }
                    is Orchestrator.Outcome.NotUnderstood -> {
                        reply.drop()
                        TrainingLog.append(activity, text, o.raw, "not_understood", PromptBuilder.format.name)
                        val msg = Lang.t(hindi, "Sorry, I didn't get that. Could you say it another way?",
                            "माफ़ कीजिए, समझ नहीं आया। क्या आप दूसरे तरीके से कह सकते हैं?")
                        botBubble(msg); say(msg, hindi); outcome = msg
                        details(o.raw, o.stats.tokensPerSecond, o.stats.timeToFirstTokenMs)
                    }
                }
            }
            steps.finish()
            Background.end(outcome, outcomeNeedsYou)
            refresh()
            scrollDown()
        }
        refresh()
    }

    private fun remember(user: String, healix: String) {
        history.add(Turn(user, healix))
        while (history.size > 4) history.removeAt(0)
    }

    /** What the background notification says when this task ends while Healix is off screen. */

    private fun act(text: String, hindi: Boolean, p: Prepared, raw: String, steps: AgentSteps?) {
        when (p) {
            is Prepared.RunNow -> {
                val go = {
                    val result = p.run()
                    botBubble(result)
                    say(result, hindi || Lang.isHindi(result))
                    remember(text, result)
                    result
                }
                if (Background.visible) outcome = go()
                else {
                    deferred = { go() }
                    outcome = Lang.t(hindi, "Ready: \u201c$text\u201d. Open Healix to finish.", "तैयार: \u201c$text\u201d। पूरा करने के लिए Healix खोलें।")
                    outcomeNeedsYou = true
                }
            }
            is Prepared.Done -> {
                doneCard(iconFor(p.icon), p.title, p.lines)
                say(p.say, hindi)
                remember(text, p.title)
                outcome = p.title
            }
            is Prepared.OpenWorkout -> {
                val msg = Lang.t(hindi, "Opening the workout camera for ${Exercises.label(p.exercise, false)}.",
                    "${Exercises.label(p.exercise, true)} के लिए कसरत कैमरा खोल रही हूँ।")
                botBubble(msg)
                if (Background.visible) main.postDelayed({ openWorkout(p.exercise, hindi) }, 300)
                else { deferred = { openWorkout(p.exercise, hindi) }; outcomeNeedsYou = true }
                outcome = msg
            }
            is Prepared.Failed -> { botBubble(p.message); say(p.message, hindi); outcome = p.message }
            is Prepared.SymptomCheck -> {
                startSymptomCheck(p.area, text)
                outcome = Lang.t(hindi, "Symptom check started in the chat.", "चैट में लक्षण जाँच शुरू हुई।")
                if (!Background.visible) outcomeNeedsYou = true
            }
            is Prepared.LabTest -> {
                if (p.kind == LabIntent.Kind.MENU) labReply(p.kind, hindi) else labOffer(p.kind, hindi)
                outcome = Lang.t(hindi, "Health check ready in the chat.", "स्वास्थ्य जाँच चैट में तैयार है।")
                if (!Background.visible) outcomeNeedsYou = true
            }
            is Prepared.ShowEmergency -> showEmergency(RedFlags.Match(text, mentalHealth = false), hindi, fromModel = true)
            is Prepared.Ask -> {
                showCard(p, hindi, text, raw)
                outcome = "${p.title}. ${p.detail}"
                outcomeNeedsYou = true
            }
        }
        steps?.finish()
    }

    private fun labName(kind: LabIntent.Kind) = when (kind) {
        LabIntent.Kind.FINGER_PULSE -> "heart rate (fingertip)"
        LabIntent.Kind.FACE_PULSE -> "heart rate (face)"
        LabIntent.Kind.BREATHING -> "breathing rate"
        LabIntent.Kind.SIT_TO_STAND -> "sit-to-stand"
        LabIntent.Kind.NEAR_VISION -> "near vision"
        else -> "health checks"
    }

    private fun labReply(kind: LabIntent.Kind, hindi: Boolean) {
        val msg = Lang.t(hindi, "Here's the check, right here. These are wellness estimates from your phone's sensors, not medical tests.",
            "जाँच यहीं है। ये फ़ोन के सेंसर से सेहत के अंदाज़े हैं, मेडिकल टेस्ट नहीं।")
        botBubble(msg); say(msg, hindi)
        showLabCard(kind, hindi)
    }

    /** "Take the balance check now?" with Start check and Not now, as in the design. */
    private fun labOffer(kind: LabIntent.Kind, hindi: Boolean) {
        val ch = Catalog.byKind(kind)
        if (ch == null) { labReply(kind, hindi); return }
        fun tt(en: String, hi: String) = Lang.t(hindi, en, hi)
        val name = tt(ch.en, ch.hi)
        val q = tt("Do you want to take the $name check now? It takes about a minute, right here.", "क्या आप अभी $name की जाँच करना चाहेंगे? यहीं, लगभग एक मिनट लगेगा।")
        botBubble(q); say(q, hindi)
        val card = K.column(activity)
        card.background = K.card(activity, 20)
        card.setPadding(dp(14), dp(14), dp(14), dp(14))
        val top = K.row(activity)
        val (fg, bg) = K.tint(ch.key)
        top.addView(K.tile(activity, if (ch.key == "pulse_finger") Ic.HEART_PULSE else ch.icon, fg, bg, 44, 22, 14))
        val w = K.column(activity)
        w.addView(K.text(activity, name, 15f, INK, bold = true))
        w.addView(K.text(activity, tt(ch.sensorEn, ch.sensorHi) + " · " + tt(ch.howEn, ch.howHi), 13f, SUB).apply { maxLines = 2 }, K.lp(top = dp(2)))
        top.addView(w, K.weight(start = dp(12)))
        card.addView(top)
        val buttons = K.row(activity)
        val start = K.primary(activity, tt("Start check", "जाँच शुरू करें"), height = 44) {
            card.animate().alpha(0f).setDuration(160).withEndAction { list.removeView(card) }.start()
            startConversation()
            labReply(kind, hindi)
        }
        start.background = Ui.rounded(Fx.NAVY, 12, activity)
        buttons.addView(start, K.weight(2f, dp(44)))
        val later = K.secondary(activity, tt("Not now", "अभी नहीं"), height = 44) {
            card.removeAllViews()
            card.addView(K.text(activity, tt("Okay. Ask any time, or open Checks.", "ठीक है। कभी भी पूछें, या जाँच टैब खोलें।"), 14f, SUB))
        }
        later.background = Ui.rounded(Color.WHITE, 12, activity, Fx.FIELD)
        buttons.addView(later, K.weight(1f, dp(44), dp(10)))
        card.addView(buttons, K.lp(top = dp(12)))
        addAnimated(card, mine = false, full = true)
    }

    /** A test a phone can't do: say so, say what can, and offer the checks Healix has. */
    private fun unsupportedReply(u: LabIntent.Unsupported, hindi: Boolean) {
        val msg = Lang.t(hindi, "Healix can't measure your ${u.en} with a phone. ${u.useEn}",
            "हीलिक्स फ़ोन से आपका ${u.hi} नहीं नाप सकती। ${u.useHi}")
        botBubble(msg); say(msg, hindi)
        val card = K.column(activity)
        card.background = K.card(activity, 20)
        card.setPadding(dp(14), dp(14), dp(14), dp(14))
        card.addView(K.text(activity, Lang.t(hindi, "What Healix can check with your phone", "हीलिक्स फ़ोन से क्या जाँच सकती है"), 14f, INK, bold = true))
        val flow = FlowRow(activity, dp(8))
        for (key in listOf("pulse_finger", "breathing", "walk_test", "balance", "steadiness", "tapping", "reaction", "near_vision")) {
            val ch = Catalog.byKey(key) ?: continue
            val c = K.chip(activity, Lang.t(hindi, ch.en, ch.hi), Fx.INK, Fx.CANVAS)
            Fx.pressable(c)
            c.setOnClickListener { labOffer(ch.kind, hindi) }
            flow.addView(c)
        }
        card.addView(flow, K.lp(top = dp(10)))
        addAnimated(card, mine = false, full = true)
    }

    /** Checked medicine help: the screen shows the label directions; the model never writes doses. */
    private fun showMedicine(a: MedicineGuide.Answer, hindi: Boolean) {
        val intro = a.intro.text(hindi) + a.tips.joinToString("") { " " + it.text(hindi) }
        botBubble(intro)
        say(MedicineGuide.spoken(a, hindi), hindi)
        a.entries.forEachIndexed { i, e -> main.postDelayed({ addAnimated(medicineCard(e, a, hindi), mine = false, full = true) }, 120L * (i + 1)) }
        remember(lastText, a.intro.en)
    }

    private fun medicineCard(e: MedicineGuide.Entry, a: MedicineGuide.Answer, hindi: Boolean): View {
        fun tt(x: MedicineGuide.T) = x.text(hindi)
        fun l(en: String, hi: String) = Lang.t(hindi, en, hi)
        val card = K.column(activity)
        card.background = K.card(activity, 20)
        card.setPadding(dp(16), dp(16), dp(16), dp(16))
        val head = K.row(activity)
        head.addView(K.tile(activity, Ic.PILL, Fx.INDIGO, Fx.INFO_BG, 40, 22, 12))
        val hw = K.column(activity)
        hw.addView(K.heading(activity, tt(e.name), 17f))
        hw.addView(K.text(activity, if (e.prescription) l("Prescription only", "सिर्फ़ डॉक्टर के पर्चे पर") else l("Common medicine · read the label", "आम दवा · लेबल पढ़ें"), 12.5f,
            if (e.prescription) Fx.URGENT else SUB, bold = true), K.lp(top = dp(2)))
        head.addView(hw, K.weight(start = dp(12)))
        card.addView(head)
        fun label(s: String) = card.addView(K.text(activity, s, 12.5f, SUB, bold = true).apply { letterSpacing = 0.02f }, K.lp(top = dp(14)))
        label(l("Used for", "किसलिए"))
        card.addView(K.text(activity, tt(e.usedFor), 15f, INK), K.lp(top = dp(3)))
        if (a.child) {
            val box = K.text(activity, tt(e.child), 15f, 0xFF0E3F86.toInt(), bold = true)
            box.background = Ui.rounded(Fx.INFO_BG, 12, activity)
            box.setPadding(dp(14), dp(12), dp(14), dp(12))
            label(l("For a child", "बच्चे के लिए"))
            card.addView(box, K.lp(top = dp(6)))
        } else if (e.adult != null) {
            label(l("Adults and children 12+", "बड़े और 12+ साल के बच्चे"))
            val dose = K.text(activity, tt(e.adult), 15f, INK, bold = true)
            dose.background = Ui.rounded(Fx.CANVAS, 12, activity)
            dose.setPadding(dp(14), dp(12), dp(14), dp(12))
            card.addView(dose, K.lp(top = dp(6)))
            e.maxDay?.let { card.addView(K.text(activity, tt(it), 14f, Fx.WATCH, bold = true), K.lp(top = dp(8))) }
        }
        if (a.pregnant) {
            val p = K.text(activity, l("Pregnant or breastfeeding: ask a doctor or pharmacist before taking any medicine.", "गर्भवती हैं या दूध पिलाती हैं: कोई भी दवा लेने से पहले डॉक्टर या फ़ार्मासिस्ट से पूछें।"), 14f, 0xFF3D2600.toInt(), bold = true)
            p.background = Ui.rounded(Fx.WATCH_BG, 12, activity, Fx.AMBER_LINE)
            p.setPadding(dp(14), dp(12), dp(14), dp(12))
            card.addView(p, K.lp(top = dp(10)))
        }
        if (e.askFirst.isNotEmpty()) {
            label(if (e.prescription) l("Important", "ज़रूरी") else l("Ask a doctor first if", "पहले डॉक्टर से पूछें अगर"))
            for (x in e.askFirst) {
                val r = K.row(activity, Gravity.TOP)
                r.addView(IconView(activity, Ic.INFO, Fx.INDIGO), LinearLayout.LayoutParams(dp(16), dp(16)).apply { topMargin = dp(2) })
                r.addView(K.text(activity, tt(x), 14f, INK), K.weight(start = dp(10)))
                card.addView(r, K.lp(top = dp(6)))
            }
        }
        label(l("Good to know", "ध्यान रखें"))
        for (x in e.warnings) {
            val r = K.row(activity, Gravity.TOP)
            r.addView(IconView(activity, Ic.ALERT, Fx.URGENT), LinearLayout.LayoutParams(dp(16), dp(16)).apply { topMargin = dp(2) })
            r.addView(K.text(activity, tt(x), 14f, INK), K.weight(start = dp(10)))
            card.addView(r, K.lp(top = dp(6)))
        }
        if (!a.child && !e.prescription) card.addView(K.text(activity, tt(e.child), 13f, SUB), K.lp(top = dp(12)))
        card.addView(K.text(activity, l("From standard label directions. Your pack's label comes first. Healix doesn't start, stop or change prescription medicines.",
            "मानक लेबल निर्देशों से। आपके पैक का लेबल पहले है। हीलिक्स डॉक्टर की लिखी दवा शुरू, बंद या बदलने को नहीं कहती।"), 12f, SUB), K.lp(top = dp(12)))
        return card
    }

    /** Runs a health check inside a card in the conversation (one at a time). */
    private fun showLabCard(kind: LabIntent.Kind, hindi: Boolean) {
        closeInlineLab(animate = false)
        val lab = LabScreen(activity, { closeInlineLab(animate = true) }, { busy, line -> labBusy(busy, line) }, { q -> ask(q) }, inline = true)
        lab.hindi = hindi
        lab.open(kind)
        val box = FrameLayout(activity)
        box.background = Fx.glass(activity, 24, 0xF7FFFFFF.toInt())
        box.elevation = dp(4).toFloat()
        box.setPadding(dp(12), dp(10), dp(12), dp(12))
        box.addView(lab.view)
        inlineLab = lab
        inlineLabBox = box
        addAnimated(box, mine = false, full = true)
    }

    private fun closeInlineLab(animate: Boolean) {
        val lab = inlineLab ?: return
        val box = inlineLabBox
        inlineLab = null; inlineLabBox = null
        lab.stop()
        if (box == null) return
        if (!animate) {
            // An older check folds into one line, so the chat shows what was there.
            (box as? FrameLayout)?.removeAllViews()
            val t = TextView(activity)
            t.text = Lang.t(lab.hindi, "Health check closed", "स्वास्थ्य जाँच बंद")
            t.textSize = 13.5f; t.setTextColor(SUB)
            (box as? FrameLayout)?.addView(t)
            return
        }
        box.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(200).withEndAction { list.removeView(box) }.start()
    }

    /** Called by MainActivity when the camera permission comes back for a check in the chat. */
    fun onLabCameraPermission(granted: Boolean) { inlineLab?.onCameraPermission(granted) }

    /** A workout from the camera screen was saved. */
    fun workoutSaved(e: WorkoutEntry, hindi: Boolean) {
        startConversation()
        val today = FitnessStore.summary(activity, ActivityQuestion.Period.TODAY, hindi)
        val head = Lang.t(hindi, "Saved: ${e.describe(false)}", "सेव किया: ${e.describe(true)}")
        doneCard(Ic.CAMERA, head, today.lines().drop(1))
        say(Lang.t(hindi, "Great work! ${e.describe(false)} saved.", "शाबाश! ${e.describe(true)} सेव हो गया।"), hindi)
        remember("camera workout", head)
    }

    // --- cards ------------------------------------------------------------------------------

    private fun card(color: Int): LinearLayout {
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.background = Fx.glass(activity, 22, (color and 0x00FFFFFF) or 0xF2000000.toInt())
        box.elevation = dp(2).toFloat()
        box.setPadding(dp(16), dp(14), dp(16), dp(14))
        return box
    }

    private fun doneCard(icon: Ic, title: String, lines: List<String>) {
        startConversation()
        val box = card(0xFFF1F7F4.toInt())
        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.CENTER_VERTICAL)
        head.addView(Icons.box(activity, icon, Fx.INDIGO, 22, 40, Ui.rounded(Fx.INFO_BG, 20, activity)), LinearLayout.LayoutParams(dp(40), dp(40)))
        val t = TextView(activity)
        t.text = title
        t.textSize = 17f
        t.setTextColor(INK)
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        t.setPadding(dp(12), 0, 0, 0)
        head.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(head)
        for (l in lines) {
            val v = TextView(activity)
            v.text = l
            v.textSize = 15f
            v.setTextColor(INK)
            v.setPadding(dp(52), dp(4), 0, 0)
            box.addView(v)
        }
        addAnimated(box, mine = false, full = true)
    }

    private fun warningCard(text: String) {
        val box = card(0xFFFFF4E5.toInt())
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(IconView(activity, Ic.ALERT, Fx.WATCH), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10); topMargin = dp(2) })
        val v = TextView(activity)
        v.text = text
        v.textSize = 14.5f
        v.setTextColor(Fx.WATCH)
        v.setLineSpacing(0f, 1.15f)
        row.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(row)
        addAnimated(box, mine = false, full = true)
    }

    private fun showCard(ask: Prepared.Ask, hindi: Boolean, userText: String, raw: String) {
        openCard?.let { cancelCard(it, quiet = true) }
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.background = Fx.glass(activity, 24, 0xFAFFFFFF.toInt())
        box.elevation = dp(6).toFloat()
        box.setPadding(dp(18), dp(16), dp(18), dp(14))

        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.CENTER_VERTICAL)
        head.addView(Icons.box(activity, iconFor(ask.icon), Fx.INDIGO, 24, 46, Ui.rounded(Fx.INFO_BG, 23, activity)), LinearLayout.LayoutParams(dp(46), dp(46)))
        val titleBox = LinearLayout(activity)
        titleBox.orientation = LinearLayout.VERTICAL
        titleBox.setPadding(dp(12), 0, 0, 0)
        val t = TextView(activity)
        t.text = ask.title
        t.textSize = 19f
        t.setTextColor(INK)
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        titleBox.addView(t)
        val d = TextView(activity)
        d.text = ask.detail
        d.textSize = 15f
        d.setTextColor(SUB)
        titleBox.addView(d)
        head.addView(titleBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(head)

        val buttons = LinearLayout(activity)
        buttons.orientation = LinearLayout.VERTICAL
        buttons.setPadding(0, dp(10), 0, 0)
        val card = OpenCard(ask, box, buttons, hindi, userText, raw)
        ask.choices.forEach { c ->
            buttons.addView(bigButton(c.label, c.primary) { choose(card, c.label) { c.run() } }, buttonLp())
        }
        val cancel = TextView(activity)
        cancel.text = ask.cancelLabel
        cancel.textSize = 17f
        cancel.setTextColor(SUB)
        cancel.gravity = Gravity.CENTER
        cancel.setPadding(0, dp(12), 0, dp(4))
        cancel.setOnClickListener { cancelCard(card) }
        buttons.addView(cancel)
        box.addView(buttons)

        addAnimated(box, mine = false, full = true)
        openCard = card
        val spoken = if (ask.icon == "pill") "${ask.title}. ${ask.detail}" else ask.title
        say(spoken, hindi)
    }

    private fun buttonLp(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
        lp.topMargin = dp(8)
        return lp
    }

    private fun bigButton(label: String, primary: Boolean, onClick: () -> Unit): TextView {
        val b = TextView(activity)
        b.text = label
        b.textSize = 17f
        b.gravity = Gravity.CENTER
        b.maxLines = 1
        b.setTextColor(if (primary) Color.WHITE else INK)
        b.background = if (primary) Fx.gradient(activity, 26) else Fx.glass(activity, 26, FILL)
        pressable(b)
        b.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        return b
    }

    private fun choose(card: OpenCard, label: String, run: () -> String) {
        if (openCard !== card) return
        openCard = null
        voice.cancelListening()
        TrainingLog.append(activity, card.userText, card.raw, "approved", PromptBuilder.format.name)
        closeCard(card, label, Fx.GOOD)
        val result = run()
        botBubble(result)
        say(result, card.hindi)
        remember(card.userText, result)
    }

    private fun cancelCard(card: OpenCard, quiet: Boolean = false) {
        if (openCard !== card) return
        openCard = null
        voice.cancelListening()
        TrainingLog.append(activity, card.userText, card.raw, "declined", PromptBuilder.format.name)
        closeCard(card, Lang.t(card.hindi, "Cancelled", "रद्द किया"), SUB)
        if (!quiet) {
            botBubble(card.ask.cancelMessage)
            say(card.ask.cancelMessage, card.hindi)
        }
    }

    private fun closeCard(card: OpenCard, note: String, color: Int) {
        card.buttons.removeAllViews()
        val n = TextView(activity)
        n.text = note
        n.textSize = 15f
        n.setTextColor(color)
        n.setPadding(0, dp(4), 0, 0)
        card.buttons.addView(n)
    }

    // --- emergency ---------------------------------------------------------------------------

    private fun showEmergency(match: RedFlags.Match, hindi: Boolean, fromModel: Boolean) {
        startConversation()
        alertUntil = System.currentTimeMillis() + 4000
        updateOrb()
        main.postDelayed({ updateOrb() }, 4100)
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.background = Ui.rounded(Ui.DANGER_LIGHT, 22, activity, Ui.DANGER)
        box.setPadding(dp(18), dp(16), dp(18), dp(16))
        val c = Column(activity, box)
        val heading = when {
            match.mentalHealth -> Lang.t(hindi, "You don't have to face this alone", "आप अकेले नहीं हैं")
            fromModel -> Lang.t(hindi, "Do you need help now?", "क्या आपको अभी मदद चाहिए?")
            else -> Lang.t(hindi, "This may be an emergency", "यह इमरजेंसी हो सकती है")
        }
        c.text(heading, 20f, bold = true, color = Ui.DANGER)
        val body = when {
            match.mentalHealth -> Lang.t(hindi,
                "Please talk to someone now. Tele-MANAS is free, day and night: 14416. If you are in danger right now, call 112.",
                "कृपया अभी किसी से बात करें। टेली-मानस मुफ़्त है, दिन-रात: 14416। अगर अभी ख़तरा है तो 112 पर फ़ोन करें।")
            fromModel -> Lang.t(hindi,
                "If you feel very unwell or are hurt, call 112 or ask someone near you for help.",
                "अगर तबीयत बहुत ख़राब है या चोट लगी है, तो 112 पर फ़ोन करें या पास में किसी से मदद माँगें।")
            else -> Lang.t(hindi,
                "You mentioned \"${match.phrase}\". Please get help now: call 112, or ask someone to take you to a hospital.",
                "आपने \"${match.phrase}\" कहा। कृपया अभी मदद लें: 112 पर फ़ोन करें, या किसी से अस्पताल ले चलने को कहें।")
        }
        c.text(body, 16f)
        val b112 = c.button(Lang.t(hindi, "Call 112 (emergency)", "112 पर फ़ोन करें")) { Skills.dialNumber(activity, "112") }
        b112.background = Ui.rounded(Ui.DANGER, 28, activity)
        if (match.mentalHealth) c.button(Lang.t(hindi, "Call Tele-MANAS 14416", "टेली-मानस 14416"), primary = false) {
            Skills.dialNumber(activity, "14416")
        }
        c.muted(Lang.t(hindi, "The dialer opens with the number; you press the green button.",
            "डायलर में नंबर खुलेगा; हरा बटन आप दबाइए।"))
        addAnimated(box, mine = false, full = true)
        say("$heading. $body", hindi)
    }

    // --- the agents at work, inline (like a "thinking" line you can open) ----------------------

    private inner class AgentSteps {
        private val box = LinearLayout(activity)
        private val head = TextView(activity)
        private val detail = LinearLayout(activity)
        private val names = ArrayList<String>()
        private val lines = ArrayList<String>()
        private var open = false
        private var finished = false
        private var dots = 0
        private var current = ""
        private val tick = object : Runnable {
            override fun run() {
                if (finished) return
                dots = (dots + 1) % 4
                head.text = current
                main.postDelayed(this, 320)
            }
        }

        private val dotsView = LogoSpinner(activity)

        init {
            box.orientation = LinearLayout.VERTICAL
            head.textSize = 13.5f
            head.setTextColor(SUB)
            head.setPadding(dp(2), dp(10), dp(2), dp(2))
            val headRow = LinearLayout(activity)
            headRow.orientation = LinearLayout.HORIZONTAL
            headRow.setGravity(Gravity.CENTER_VERTICAL)
            headRow.setPadding(0, dp(8), 0, 0)
            headRow.addView(dotsView, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) })
            head.setPadding(0, 0, 0, 0)
            headRow.addView(head, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            box.addView(headRow)
            detail.orientation = LinearLayout.VERTICAL
            detail.visibility = View.GONE
            detail.setPadding(dp(14), dp(2), 0, dp(4))
            box.addView(detail)
            head.setOnClickListener { toggle() }
            addAnimated(box, mine = false, full = true)
            main.post(tick)
        }

        private fun label(a: Orchestrator.Agent) = when (a) {
            Orchestrator.Agent.TRIAGE -> "Triage"
            Orchestrator.Agent.KNOWLEDGE -> "Knowledge"
            Orchestrator.Agent.PLANNER -> "Planner"
            Orchestrator.Agent.WRITER -> "Writer"
            Orchestrator.Agent.SAFETY -> "Safety"
        }

        fun start(a: Orchestrator.Agent, what: String) {
            current = "${label(a)}: $what"
            if (label(a) !in names) names += label(a)
        }

        fun done(a: Orchestrator.Agent, what: String) { addLine("${label(a)} · $what") }

        fun tool(what: String) {
            if ("Action" !in names) names += "Action"
            addLine("Action · $what")
        }

        fun note(what: String) = addLine("Safety · $what")

        private fun addLine(s: String) {
            lines += s
            val t = TextView(activity)
            t.text = s
            t.textSize = 12.5f
            t.setTextColor(SUB)
            t.setPadding(0, dp(2), 0, dp(2))
            detail.addView(t)
        }

        private fun toggle() {
            if (!finished) return
            open = !open
            detail.visibility = if (open) View.VISIBLE else View.GONE
            paintHead()
            if (open) { detail.alpha = 0f; detail.animate().alpha(1f).setDuration(180).start() }
        }

        private fun paintHead() {
            head.text = names.joinToString(" · ") + (if (open) "   ▴" else "   ▾")
        }

        fun finish() {
            if (finished) return
            finished = true
            main.removeCallbacks(tick)
            dotsView.running = false
            dotsView.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(220).withEndAction { (dotsView.parent as? LinearLayout)?.removeView(dotsView) }.start()
            if (names.isEmpty()) { list.removeView(box); return }
            paintHead()
        }
    }

    /**
     * The answer as it streams: the text grows smoothly (a few characters each frame,
     * catching up faster when it falls behind) with a soft caret at the end.
     */
    private inner class Streamer {
        private var view: TextView? = null
        private var target = ""
        private var shownLen = 0
        private var done = false
        private val frame = object : Runnable {
            override fun run() {
                val v = view ?: return
                if (shownLen < target.length) {
                    val behind = target.length - shownLen
                    shownLen += maxOf(1, behind / 6)
                    if (shownLen > target.length) shownLen = target.length
                }
                v.text = if (done && shownLen >= target.length) target else target.substring(0, shownLen) + "  ▍"
                if (shownLen < target.length || !done) main.postDelayed(this, 16)
                scrollDownSoft()
            }
        }

        fun show(text: String) {
            if (text.isEmpty()) return
            if (!text.startsWith(target.substring(0, minOf(shownLen, target.length)))) shownLen = 0
            target = text
            if (view == null) { view = botBubble(""); main.post(frame) }
        }

        fun finish(text: String) {
            done = true
            if (view == null) { botBubble(text); return }
            target = text
            if (shownLen > target.length) shownLen = 0
            main.removeCallbacks(frame)
            main.post(frame)
        }

        fun drop() {
            done = true
            main.removeCallbacks(frame)
            view?.let { v -> list.removeView(v.parent as? View ?: v) }
            view = null
        }
    }

    // --- bubbles ----------------------------------------------------------------------------------

    private fun details(raw: String, tps: Double, ttftMs: Double) {
        if (!AppPrefs.showDetails(activity)) return
        val t = TextView(activity)
        t.text = "model: ${raw.trim().take(160)}   ·   ${(ttftMs / 1000).f1()} s to first word, ${tps.f1()} tokens/s"
        t.textSize = 11f
        t.setTextColor(SUB)
        t.typeface = Typeface.MONOSPACE
        list.addView(t)
    }

    private fun userBubbleGradient() = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Fx.INDIGO, 0xFF3B82F6.toInt(), Fx.TEAL)).apply {
        setCornerRadii(floatArrayOf(r(22), r(22), r(22), r(22), r(6), r(6), r(22), r(22)))
    }

    private fun userBubbleBg(color: Int) = GradientDrawable().apply {
        setColor(color)
        setCornerRadii(floatArrayOf(r(20), r(20), r(20), r(20), r(6), r(6), r(20), r(20)))
    }

    private fun userBubble(text: String) {
        val t = TextView(activity)
        t.text = text
        t.textSize = 15.5f
        t.setTextColor(Color.WHITE)
        t.typeface = Type.body(activity)
        t.setLineSpacing(0f, 1.12f)
        t.background = userBubbleBg(Fx.NAVY)
        t.maxWidth = (activity.resources.displayMetrics.widthPixels * 0.78f).toInt()
        t.setPadding(dp(15), dp(11), dp(15), dp(11))
        addAnimated(t, mine = true)
    }

    /** Healix's reply: the small logo, then a white bubble (as in the design). */
    private fun botBubble(text: String, animate: Boolean = true): TextView {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.setGravity(Gravity.BOTTOM)
        val logo = android.widget.ImageView(activity)
        logo.setImageResource(activity.resources.getIdentifier("healix_mark", "drawable", activity.packageName))
        row.addView(logo, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) })
        val t = TextView(activity)
        t.text = text
        t.textSize = 15.5f
        t.setTextColor(INK)
        t.typeface = Type.body(activity)
        t.setLineSpacing(0f, 1.22f)
        t.setTextIsSelectable(true)
        t.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            setStroke(maxOf(1, dp(1)), Fx.GLASS_LINE)
            setCornerRadii(floatArrayOf(r(20), r(20), r(20), r(20), r(20), r(20), r(6), r(6)))
        }
        t.maxWidth = (activity.resources.displayMetrics.widthPixels * 0.80f).toInt()
        t.setPadding(dp(14), dp(12), dp(14), dp(12))
        row.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addAnimated(row, mine = false, full = true, animate = animate)
        return t
    }

    private fun r(v: Int) = dp(v).toFloat()

    private fun addAnimated(v: View, mine: Boolean, full: Boolean = false, animate: Boolean = true) {
        val lp = LinearLayout.LayoutParams(
            if (full) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        lp.topMargin = dp(if (mine) 16 else 6)
        lp.gravity = if (mine) Gravity.END else Gravity.START
        if (!full && mine) lp.marginStart = dp(56)
        list.addView(v, lp)
        if (animate) Fx.enter(v, fromRight = mine)
        scrollDown()
    }

    private fun scrollDown() = scroll.post { scroll.smoothScrollTo(0, list.height) }

    private fun scrollDownSoft() {
        val now = System.currentTimeMillis()
        if (now - lastSoftScroll < 120) return
        lastSoftScroll = now
        scroll.post { scroll.smoothScrollTo(0, list.height) }
    }

    // --- symptom check agent, SOS, voice from Home -------------------------------------------


    /** Starts the symptom check agent as a card in the chat; [area] null asks what's wrong first. */
    fun startSymptomCheck(area: SymptomCheck.Area? = null, said: String = "") {
        startConversation()
        val hindi = if (said.isNotBlank()) Lang.isHindi(said) else AppPrefs.hindiUi(activity)
        val intro = if (area != null) Lang.t(hindi, "Let's check your ${SymptomCheck.areaName(area, false).lowercase()}. A few quick questions.",
            "आपकी ${SymptomCheck.areaName(area, true)} की जाँच करते हैं। कुछ छोटे सवाल।")
            else Lang.t(hindi, "Let's check how you're feeling. A few quick questions.", "देखते हैं आप कैसा महसूस कर रहे हैं। कुछ छोटे सवाल।")
        botBubble(intro); say(intro, hindi)
        val flow = SymptomFlow(activity, hindi, area, said, SymptomCheck.detectDuration(said), object : SymptomFlow.Events {
            override fun changed() { scrollDownSoft() }
            override fun finished(level: SymptomCheck.Level, title: String, say: String) {
                say(say, hindi)
                remember(said.ifBlank { "symptom check" }, title)
                outcome = title
                if (level == SymptomCheck.Level.EMERGENCY) { alertUntil = System.currentTimeMillis() + 4000; updateOrb() }
                scrollDown()
            }
            override fun ask(question: String) { lastFromVoice = false; submit(question) }
            override fun call(number: String) { Skills.dialNumber(activity, number) }
        })
        symptomFlow = flow
        addAnimated(flow.view, mine = false, full = true)
    }

    /** The SOS from Home: the emergency card in the chat. */
    fun sos() = showEmergency(RedFlags.Match("emergency", mentalHealth = false), hindi = AppPrefs.hindiUi(activity), fromModel = true)

    /** The mic on Home: listen straight away. */
    fun listenNow() { if (!voice.listening) startListening() }

    private fun iconFor(key: String): Ic = when (key) {
        "pill" -> Ic.PILL
        "dumbbell" -> Ic.DUMBBELL
        "chart" -> Ic.CHART
        "clock" -> Ic.CLOCK
        "camera" -> Ic.CAMERA
        else -> Ic.CHECK
    }

    fun onPause() {
        inlineLab?.onPause()
        voice.cancelListening()
        voice.stopSpeaking()
        updateOrb(); paintActionButton()
    }

    fun onDestroy() { voice.shutdown() }

    fun onResume() {
        Background.cancelDone()
        voice.online = AppPrefs.voiceOnline(activity)
        deferred?.let { deferred = null; it() }
    }

    /** A health check started or ended on the lab screen. */
    @Suppress("UNUSED_PARAMETER")
    fun labBusy(busy: Boolean, line: String) {}

    /** A question handed over from a health check result. */
    fun ask(text: String) {
        lastFromVoice = false
        submit(text)
    }

    /** Android 13 and newer: ask once, so Healix can say when a background task is done. */
    private fun maybeAskNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33 || AppPrefs.askedNotifications(activity)) return
        AppPrefs.setAskedNotifications(activity)
        val perm = "android.permission.POST_NOTIFICATIONS"
        if (activity.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED)
            activity.requestPermissions(arrayOf(perm), REQUEST_NOTIFICATIONS)
    }

    companion object {
        const val REQUEST_CONTACTS = 42
        const val REQUEST_MIC = 43
        const val REQUEST_NOTIFICATIONS = 45
        const val REQUEST_STEPS = 46
        const val REQUEST_SYSTEM_VOICE = 48
        const val BG = 0xFFFFFFFF.toInt()
        const val FILL = 0xFFF3F2EF.toInt()
        const val USER = 0xFFEFEDE8.toInt()
        const val INK = 0xFF0A2A66.toInt()
        const val SUB = 0xFF4F5F78.toInt()
        const val LINE = 0x12000000
        private const val SYMPTOM_CHIP = "#symptom"
        fun granted(results: IntArray) = results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED
    }
}
