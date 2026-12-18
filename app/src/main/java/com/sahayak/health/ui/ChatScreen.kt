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
import com.sahayak.health.app.AppControl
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
import com.sahayak.health.core.AppTasks
import com.sahayak.health.core.Exercises
import com.sahayak.health.core.GateDecision
import com.sahayak.health.core.HealthGuide
import com.sahayak.health.core.InstantAnswers
import com.sahayak.health.core.LabIntent
import com.sahayak.health.core.Lang
import com.sahayak.health.core.Orchestrator
import com.sahayak.health.core.PromptBuilder
import com.sahayak.health.core.RedFlags
import com.sahayak.health.core.SpokenAnswer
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
    private val actionButton = TextView(activity)
    private val plusButton = TextView(activity)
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
    private val welcome = ScrollView(activity)
    private val welcomeTitle = TextView(activity)
    private val welcomeSub = TextView(activity)
    private val chatArea = FrameLayout(activity)
    private var started = false
    private var partialView: TextView? = null
    private val sheet = Sheet()

    init {
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BG)
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // --- slim top bar ------------------------------------------------------------
        val top = LinearLayout(activity)
        top.orientation = LinearLayout.HORIZONTAL
        top.setGravity(Gravity.CENTER_VERTICAL)
        top.setPadding(dp(14), dp(6), dp(6), dp(6))
        val logo = android.widget.ImageView(activity)
        logo.setImageResource(activity.resources.getIdentifier("healix_mark", "drawable", activity.packageName))
        logo.contentDescription = "Healix logo"
        top.addView(logo, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
        val titles = LinearLayout(activity)
        titles.orientation = LinearLayout.VERTICAL
        val title = TextView(activity)
        title.text = "Healix"
        title.textSize = 18f
        title.setTextColor(INK)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        titles.addView(title)
        modelPill.textSize = 12.5f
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
        val orbHolder = FrameLayout(activity)
        orbHolder.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(0xFF0E1A2B.toInt()) }
        orb.contentDescription = "Speak to Healix"
        orb.isClickable = true
        orb.setOnClickListener { onOrbTap() }
        orbHolder.addView(orb, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        top.addView(orbHolder, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(8) })
        val sos = TextView(activity)
        sos.text = "SOS"
        sos.textSize = 13f
        sos.setTextColor(Ui.DANGER)
        sos.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        sos.gravity = Gravity.CENTER
        sos.background = Ui.rounded(Ui.DANGER_LIGHT, 16, activity)
        sos.contentDescription = "Emergency help"
        sos.setOnClickListener { showEmergency(RedFlags.Match("emergency", mentalHealth = false), hindi = false, fromModel = true) }
        top.addView(sos, LinearLayout.LayoutParams(dp(50), dp(34)).apply { marginEnd = dp(2) })
        val gear = TextView(activity)
        gear.text = "⚙"
        gear.textSize = 20f
        gear.setTextColor(INK)
        gear.gravity = Gravity.CENTER
        gear.contentDescription = "Settings and tests"
        gear.setOnClickListener { openSettings() }
        top.addView(gear, LinearLayout.LayoutParams(dp(46), dp(46)))
        root.addView(top)
        val divider = View(activity)
        divider.setBackgroundColor(LINE)
        root.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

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
        val hero = FrameLayout(activity)
        hero.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF0A1220.toInt(), 0xFF0E2A3A.toInt(), 0xFF0B4A43.toInt())).apply { setCornerRadius(dp(30).toFloat()) }
        heroOrb.contentDescription = "Tap to speak to Healix"
        heroOrb.isClickable = true
        heroOrb.setOnClickListener { onOrbTap() }
        hero.addView(heroOrb, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(176), Gravity.TOP))
        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(22), dp(176), dp(22), dp(22))
        welcomeTitle.textSize = 26f
        welcomeTitle.setTextColor(Color.WHITE)
        welcomeTitle.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        welcomeTitle.setLineSpacing(0f, 1.05f)
        texts.addView(welcomeTitle)
        welcomeSub.textSize = 15f
        welcomeSub.setTextColor(0xB3FFFFFF.toInt())
        welcomeSub.setPadding(0, dp(6), 0, 0)
        texts.addView(welcomeSub)
        hero.addView(texts)
        col.addView(hero)

        col.addView(sectionLabel("Health"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(20) })
        suggestionGrid(col, listOf(
            Triple("💊", "Can I take paracetamol after food?", "Can I take paracetamol after food?"),
            Triple("⏰", "BP medicine at 9 PM daily", "Remind me to take my BP medicine at 9 PM every day"),
            Triple("🤕", "Sir dard ho raha hai", "sir dard ho raha hai, kya karun?"),
            Triple("🩺", "Free health checks", LAB_CHIP),
        ))
        col.addView(sectionLabel("Fitness"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) })
        suggestionGrid(col, listOf(
            Triple("🎥", "Count my squats", CAMERA_CHIP),
            Triple("💪", "I did 3 sets of 12 push-ups", "I did 3 sets of 12 push-ups"),
            Triple("📈", "How active was I this week?", "How active was I this week?"),
            Triple("▶", "Yoga for beginners on YouTube", "play yoga for beginners on YouTube"),
        ))
        col.addView(sectionLabel("Everyday"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) })
        suggestionGrid(col, listOf(
            Triple("📞", "मम्मी को फ़ोन करो", "मम्मी को फ़ोन करो"),
            Triple("🕐", "Kitne baje hain?", "kitne baje hain?"),
        ))
        val privacy = TextView(activity)
        privacy.text = "🔒  Runs on your phone · works offline"
        privacy.textSize = 13f
        privacy.setTextColor(SUB)
        privacy.gravity = Gravity.CENTER
        privacy.setPadding(0, dp(20), 0, 0)
        col.addView(privacy)
        welcome.addView(col)
        welcome.isVerticalScrollBarEnabled = false
        welcome.setBackgroundColor(BG)
        // A gentle entrance.
        col.alpha = 0f; col.translationY = dp(16).toFloat()
        col.animate().alpha(1f).translationY(0f).setStartDelay(80).setInterpolator(Ui.decelerate(2f)).setDuration(420).start()
        return welcome
    }

    private fun sectionLabel(text: String): TextView {
        val t = TextView(activity)
        t.text = text.uppercase()
        t.textSize = 12f
        t.letterSpacing = 0.08f
        t.setTextColor(SUB)
        t.setPadding(dp(4), 0, 0, dp(2))
        return t
    }

    private fun suggestionGrid(col: LinearLayout, ideas: List<Triple<String, String, String>>) {
        var row: LinearLayout? = null
        ideas.forEachIndexed { i, (emoji, label, command) ->
            if (i % 2 == 0) {
                row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(8) })
            }
            val card = LinearLayout(activity)
            card.orientation = LinearLayout.VERTICAL
            card.minimumHeight = dp(86)
            card.setPadding(dp(14), dp(12), dp(14), dp(12))
            card.background = Ui.rounded(FILL, 20, activity)
            val e = TextView(activity); e.text = emoji; e.textSize = 20f
            card.addView(e)
            val l = TextView(activity)
            l.text = label
            l.textSize = 15f
            l.setTextColor(INK)
            l.setPadding(0, dp(6), 0, 0)
            card.addView(l)
            card.contentDescription = label
            pressable(card)
            card.setOnClickListener {
                when (command) {
                    LAB_CHIP -> openLab(LabIntent.Kind.MENU, false)
                    CAMERA_CHIP -> openWorkout("squats", false)
                    else -> { lastFromVoice = false; submit(command) }
                }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            if (i % 2 == 0) lp.marginEnd = dp(8)
            row!!.addView(card, lp)
        }
    }

    /** A soft press: shrinks a little under the finger and springs back. */
    private fun pressable(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setInterpolator(Ui.overshoot(2.5f)).setDuration(240).start()
            }
            false
        }
    }

    private fun startConversation() {
        if (started) return
        started = true
        welcome.animate().alpha(0f).translationY(-dp(20).toFloat()).setDuration(220)
            .withEndAction { welcome.visibility = View.GONE }.start()
    }

    // --- composer --------------------------------------------------------------------

    private fun inputBar(): View {
        val outer = LinearLayout(activity)
        outer.orientation = LinearLayout.HORIZONTAL
        outer.setGravity(Gravity.BOTTOM)
        outer.setPadding(dp(12), dp(6), dp(12), dp(12))
        outer.setBackgroundColor(BG)

        plusButton.text = "+"
        plusButton.textSize = 26f
        plusButton.setTextColor(INK)
        plusButton.gravity = Gravity.CENTER
        plusButton.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(FILL) }
        plusButton.contentDescription = "More: live workout camera, health checks, log a workout"
        plusButton.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); showPlusSheet() }
        outer.addView(plusButton, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(8); bottomMargin = dp(3) })

        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setGravity(Gravity.CENTER_VERTICAL)
        bar.background = Ui.rounded(FILL, 26, activity)
        bar.setPadding(dp(4), dp(3), dp(4), dp(3))
        input.hint = "Ask Healix · हिंदी या English"
        input.textSize = 17f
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
        actionButton.gravity = Gravity.CENTER
        actionButton.textSize = 18f
        actionButton.setTextColor(Color.WHITE)
        actionButton.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onAction() }
        bar.addView(actionButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        outer.addView(bar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        paintActionButton()
        return outer
    }

    private var lastActionIcon = ""

    private fun paintActionButton() {
        val busy = EngineHolder.busy && EngineHolder.engine != null
        val typing = input.text.toString().isNotBlank()
        val icon = when {
            busy -> "■"
            voice.listening -> "●"
            typing -> "↑"
            else -> "🎤"
        }
        actionButton.contentDescription = when {
            busy -> "Stop"
            typing -> "Send"
            else -> "Speak"
        }
        if (icon != lastActionIcon) {
            lastActionIcon = icon
            actionButton.text = icon
            actionButton.scaleX = 0.8f; actionButton.scaleY = 0.8f
            actionButton.animate().scaleX(1f).scaleY(1f).setInterpolator(Ui.overshoot(3f)).setDuration(200).start()
        }
        val g = GradientDrawable()
        g.setShape(GradientDrawable.OVAL)
        g.setColor(when {
            voice.listening -> 0xFFFF6B3D.toInt()
            busy || typing -> INK
            else -> 0xFF0B6E4F.toInt()
        })
        actionButton.background = g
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
                panel.animate().translationY(0f).setInterpolator(Ui.decelerate(2.2f)).setDuration(320).start()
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

    private fun sheetRow(p: LinearLayout, icon: String, title: String, sub: String, selected: Boolean = false, onClick: () -> Unit) {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.setGravity(Gravity.CENTER_VERTICAL)
        row.setPadding(dp(12), dp(12), dp(12), dp(12))
        row.background = Ui.rounded(if (selected) 0xFFE8F3EE.toInt() else FILL, 18, activity)
        val i = TextView(activity)
        i.text = icon
        i.textSize = 22f
        i.gravity = Gravity.CENTER
        row.addView(i, LinearLayout.LayoutParams(dp(40), dp(40)))
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(10), 0, 0, 0)
        val t = TextView(activity); t.text = title; t.textSize = 16f; t.setTextColor(INK)
        col.addView(t)
        if (sub.isNotEmpty()) { val s = TextView(activity); s.text = sub; s.textSize = 13f; s.setTextColor(SUB); col.addView(s) }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (selected) { val c = TextView(activity); c.text = "✓"; c.textSize = 18f; c.setTextColor(0xFF0B6E4F.toInt()); row.addView(c) }
        pressable(row)
        row.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        p.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun showPlusSheet() {
        sheet.show { p ->
            sheetTitle(p, "Add to chat")
            sheetRow(p, "🎥", "Live workout camera", "Counts your reps out loud. Nothing is recorded.") {
                sheet.hide(); openWorkout("squats", Lang.isHindi(lastText))
            }
            sheetRow(p, "💪", "Log a workout", "Type it like \"20 push-ups\" or \"walked 30 min\"") {
                sheet.hide(); input.setText("I did "); input.setSelection(input.text.length); input.requestFocus()
                (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .showSoftInput(input, 0)
            }
            sheetRow(p, "📈", "My activity this week", "Workouts and today's steps") {
                sheet.hide(); askSteps(); lastFromVoice = false; submit("How active was I this week?")
            }
            sheetRow(p, "🩺", "Health checks", "Heart rate, breathing, leg strength, near vision") {
                sheet.hide(); openLab(LabIntent.Kind.MENU, Lang.isHindi(lastText))
            }
            sheetRow(p, "▶", "Play on YouTube for me",
                if (AppControl.tapperOn(activity)) "On: Healix taps the first result after you ask" else "Let Healix tap the first result (accessibility)") {
                sheet.hide(); appControlNotice()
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
                t.text = "No model yet. Open ⚙ Settings, then Setup, to add a .gguf file."
                t.textSize = 15f; t.setTextColor(INK); t.setPadding(0, dp(8), 0, dp(8))
                p.addView(t)
            }
            for (f in files) {
                val bundled = f.name == ModelFiles.BUNDLED_FILE
                val sel = current == f.name || (current == null && ModelFiles.preferred(activity)?.name == f.name)
                sheetRow(p, if (bundled) "📦" else "🧠", ModelFiles.label(f), if (bundled) "Built into the app" else "In Healix's models folder", sel) {
                    sheet.hide(); pickModel(f)
                }
            }
            sheetRow(p, "＋", "Add a model file", "Pick a .gguf from Downloads") { sheet.hide(); openSettings() }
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

    /** Before the accessibility setting: say plainly what it does (Play policy asks for this). */
    private fun appControlNotice() {
        startConversation()
        val box = card(0xFFF4F7FB.toInt())
        val c = Column(activity, box)
        c.text("▶  Let Healix tap “play” for you", 18f, bold = true)
        c.text("When you ask Healix to play something on YouTube or YouTube Music, it opens the app's search. " +
            "If you turn on Healix in Accessibility settings, it can also tap the first result for you.", 15f)
        c.muted("It only works in YouTube and YouTube Music, only in the 15 seconds after you ask, never types or taps anything else, " +
            "and reads or keeps nothing. You can turn it off any time in the same setting.")
        if (AppControl.tapperOn(activity)) c.text("✓ It's on.", 15f, color = 0xFF0B6E4F.toInt())
        else c.button("Open Accessibility settings") { AppPrefs.setSawAppControlNotice(activity); AppControl.openAccessibilitySettings(activity) }
        addAnimated(box, mine = false, full = true)
    }

    private fun askSteps() {
        if (!FitnessStore.stepPermission(activity) && android.os.Build.VERSION.SDK_INT >= 29) {
            activity.requestPermissions(arrayOf(FitnessStore.STEP_PERMISSION), REQUEST_STEPS)
        }
    }

    fun onStepsPermission(granted: Boolean) { if (granted) FitnessStore.startSteps(activity) }

    fun onBack(): Boolean {
        if (sheet.showing) { sheet.hide(); return true }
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
        welcomeTitle.text = greeting()
        when (orb.mode) {
            OrbView.Mode.LISTENING -> setCaption("Listening…", "Speak now · अब बोलिए")
            OrbView.Mode.LOADING -> setCaption("Getting ready… ${EngineHolder.loadPercent}%", "Getting ready… ${EngineHolder.loadPercent}%")
            OrbView.Mode.THINKING -> setCaption("Thinking…", "")
            OrbView.Mode.SPEAKING -> setCaption("Speaking · tap the orb to stop", "")
            OrbView.Mode.ALERT -> {}
            else -> if (EngineHolder.engine == null && EngineHolder.loadPercent < 0) {
                setCaption("", "Add a model to begin: tap the model name above")
            } else setCaption("", "Tap the orb and speak, or type below")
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

    override fun onLevel(level: Float) { orb.setLevel(level); heroOrb.setLevel(level) }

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

    override fun onSpeakStart() { updateOrb() }

    override fun onVoiceHelp(message: String, settingsAction: String, buttonLabel: String) {
        startConversation()
        val box = card(0xFFFFF5EB.toInt())
        val c = Column(activity, box)
        c.text("🔈  $message", 15f)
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
        c.text("🎤  Voice typing", 17f, bold = true)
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
        c.muted("Tried: $tried. You can switch back to offline-only in ⚙ Settings.")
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
        updateOrb()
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
        LabIntent.match(text)?.let { kind ->
            steps.tool("🩺", "Health check"); steps.finish()
            val msg = Lang.t(hindi, "Opening the health check. These are wellness estimates from your phone's sensors, not medical tests.",
                "स्वास्थ्य जाँच खोल रही हूँ। ये फ़ोन के सेंसर से सेहत के अंदाज़े हैं, मेडिकल टेस्ट नहीं।")
            botBubble(msg); say(msg, hindi)
            main.postDelayed({ openLab(kind, hindi) }, 450)
            return
        }
        if (wantsCamera(text)) {
            val ex = Exercises.find(text) ?: "squats"
            steps.tool("🎥", "Live workout: ${Exercises.label(ex, false)}"); steps.finish()
            main.postDelayed({ openWorkout(ex, hindi) }, 250)
            return
        }
        if (WorkoutParser.isLog(text)) {
            WorkoutParser.parse(text, System.currentTimeMillis())?.let {
                steps.tool("🏋", "Fitness log"); steps.finish()
                act(text, hindi, skills.logWorkout("", "", text, hindi), "", null); return
            }
        }
        ActivityQuestion.match(text)?.let { period ->
            steps.tool("📈", "Activity summary"); steps.finish()
            askSteps()
            act(text, hindi, skills.activity(period, hindi), "", null); return
        }
        AppTasks.match(text)?.let { task ->
            steps.tool("▶", "${task.app.label}: ${task.query}"); steps.finish()
            act(text, hindi, skills.appTask(task, hindi), "", null); return
        }
        InstantAnswers.match(text)?.let { kind ->
            steps.tool("🕐", "Clock"); steps.finish()
            instantAnswer(kind, hindi); return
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
            } else botBubble("The model isn't loaded yet. Tap the model name at the top, or open ⚙ Settings, then Setup, to add one.")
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

    private fun instantAnswer(kind: InstantAnswers.Kind, hindi: Boolean) {
        val now = Calendar.getInstance()
        val h = now.get(Calendar.HOUR_OF_DAY)
        val m = now.get(Calendar.MINUTE)
        val h12 = if (h % 12 == 0) 12 else h % 12
        val text = when (kind) {
            InstantAnswers.Kind.TIME -> if (hindi) {
                val part = when (h) { in 4..11 -> "सुबह"; in 12..15 -> "दोपहर"; in 16..19 -> "शाम"; else -> "रात" }
                "अभी $part के $h12:%02d बजे हैं।".format(m)
            } else "It's $h12:%02d %s.".format(m, if (h < 12) "AM" else "PM")
            InstantAnswers.Kind.DATE -> {
                val loc = if (hindi) Locale("hi", "IN") else Locale("en", "IN")
                val d = SimpleDateFormat("EEEE, d MMMM yyyy", loc).format(now.time)
                Lang.t(hindi, "Today is $d.", "आज $d है।")
            }
        }
        botBubble(text)
        say(text, hindi)
    }

    /** What the background notification says when this task ends while Healix is off screen. */
    private var outcome: String? = null
    private var outcomeNeedsYou = false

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
                doneCard(p.icon, p.title, p.lines)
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
            is Prepared.NeedsContactsPermission -> {
                pendingAfterPermission = text
                val msg = Lang.t(hindi, "To call someone I need to see your contacts. Please allow it.",
                    "फ़ोन लगाने के लिए मुझे आपके संपर्क देखने होंगे। कृपया अनुमति दें।")
                botBubble(msg)
                outcome = msg; outcomeNeedsYou = true
                if (Background.visible) activity.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQUEST_CONTACTS)
                else deferred = { activity.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQUEST_CONTACTS) }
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

    /** Called by MainActivity after the contacts permission prompt. */
    fun onContactsPermission(granted: Boolean) {
        val text = pendingAfterPermission ?: return
        pendingAfterPermission = null
        if (granted) handle(text) else botBubble("Without contacts I can't call anyone. You can allow it later in the phone's Settings.")
    }

    /** A workout from the camera screen was saved. */
    fun workoutSaved(e: WorkoutEntry, hindi: Boolean) {
        startConversation()
        val today = FitnessStore.summary(activity, ActivityQuestion.Period.TODAY, hindi)
        val head = Lang.t(hindi, "Saved: ${e.describe(false)}", "सेव किया: ${e.describe(true)}")
        doneCard("🎥", head, today.lines().drop(1))
        say(Lang.t(hindi, "Great work! ${e.describe(false)} saved.", "शाबाश! ${e.describe(true)} सेव हो गया।"), hindi)
        remember("camera workout", head)
    }

    // --- cards ------------------------------------------------------------------------------

    private fun card(color: Int): LinearLayout {
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.background = Ui.rounded(color, 22, activity)
        box.setPadding(dp(16), dp(14), dp(16), dp(14))
        return box
    }

    private fun doneCard(icon: String, title: String, lines: List<String>) {
        startConversation()
        val box = card(0xFFF1F7F4.toInt())
        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.CENTER_VERTICAL)
        val i = TextView(activity)
        i.text = icon
        i.textSize = 20f
        i.gravity = Gravity.CENTER
        i.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(Color.WHITE) }
        head.addView(i, LinearLayout.LayoutParams(dp(40), dp(40)))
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
        val v = TextView(activity)
        v.text = "⚠  $text"
        v.textSize = 14.5f
        v.setTextColor(0xFF6B4500.toInt())
        v.setLineSpacing(0f, 1.15f)
        box.addView(v)
        addAnimated(box, mine = false, full = true)
    }

    private fun showCard(ask: Prepared.Ask, hindi: Boolean, userText: String, raw: String) {
        openCard?.let { cancelCard(it, quiet = true) }
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.background = Ui.rounded(Color.WHITE, 22, activity, 0x1F000000)
        box.elevation = dp(4).toFloat()
        box.setPadding(dp(18), dp(16), dp(18), dp(14))

        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.CENTER_VERTICAL)
        val icon = TextView(activity)
        icon.text = ask.icon
        icon.textSize = 24f
        icon.gravity = Gravity.CENTER
        icon.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(FILL) }
        head.addView(icon, LinearLayout.LayoutParams(dp(46), dp(46)))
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
        val spoken = if (ask.icon == "💊") "${ask.title}. ${ask.detail}" else ask.title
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
        b.background = Ui.rounded(if (primary) INK else FILL, 26, activity)
        pressable(b)
        b.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        return b
    }

    private fun choose(card: OpenCard, label: String, run: () -> String) {
        if (openCard !== card) return
        openCard = null
        voice.cancelListening()
        TrainingLog.append(activity, card.userText, card.raw, "approved", PromptBuilder.format.name)
        closeCard(card, "✓  $label", 0xFF0B6E4F.toInt())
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
                head.text = "◌  $current" + ".".repeat(dots)
                main.postDelayed(this, 320)
            }
        }

        init {
            box.orientation = LinearLayout.VERTICAL
            head.textSize = 13.5f
            head.setTextColor(SUB)
            head.setPadding(dp(2), dp(10), dp(2), dp(2))
            box.addView(head)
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

        fun done(a: Orchestrator.Agent, what: String) { addLine("✓  ${label(a)} · $what") }

        fun tool(icon: String, what: String) {
            if ("Action" !in names) names += "Action"
            addLine("$icon  Action · $what")
        }

        fun note(what: String) = addLine("🛡  $what")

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
            head.text = (if (open) "⌄  " else "›  ") + names.joinToString(" · ")
        }

        fun finish() {
            if (finished) return
            finished = true
            main.removeCallbacks(tick)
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
            view?.let { list.removeView(it) }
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

    private fun userBubbleBg(color: Int) = GradientDrawable().apply {
        setColor(color)
        setCornerRadii(floatArrayOf(r(20), r(20), r(20), r(20), r(6), r(6), r(20), r(20)))
    }

    private fun userBubble(text: String) {
        val t = TextView(activity)
        t.text = text
        t.textSize = 17f
        t.setTextColor(INK)
        t.setLineSpacing(0f, 1.1f)
        t.background = userBubbleBg(USER)
        t.setPadding(dp(16), dp(10), dp(16), dp(10))
        addAnimated(t, mine = true)
    }

    private fun botBubble(text: String, animate: Boolean = true): TextView {
        val t = TextView(activity)
        t.text = text
        t.textSize = 17f
        t.setTextColor(INK)
        t.setLineSpacing(0f, 1.25f)
        t.setTextIsSelectable(true)
        t.setPadding(dp(2), dp(4), dp(2), dp(2))
        addAnimated(t, mine = false, full = true, animate = animate)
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
        if (animate) {
            v.alpha = 0f
            v.translationY = dp(14).toFloat()
            v.animate().alpha(1f).translationY(0f).setInterpolator(Ui.decelerate(2f)).setDuration(300).start()
        }
        scrollDown()
    }

    private fun scrollDown() = scroll.post { scroll.smoothScrollTo(0, list.height) }

    private var lastSoftScroll = 0L
    private fun scrollDownSoft() {
        val now = System.currentTimeMillis()
        if (now - lastSoftScroll < 120) return
        lastSoftScroll = now
        scroll.post { scroll.smoothScrollTo(0, list.height) }
    }

    fun onPause() {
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
        const val INK = 0xFF16181A.toInt()
        const val SUB = 0xFF7C8085.toInt()
        const val LINE = 0x12000000
        private const val LAB_CHIP = "#lab"
        private const val CAMERA_CHIP = "#camera"
        fun granted(results: IntArray) = results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED
    }
}
