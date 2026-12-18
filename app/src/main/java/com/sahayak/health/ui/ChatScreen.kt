package com.sahayak.health.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.sahayak.health.app.AppPrefs
import com.sahayak.health.app.Background
import com.sahayak.health.app.EngineHolder
import com.sahayak.health.app.Prepared
import com.sahayak.health.app.Skills
import com.sahayak.health.app.TrainingLog
import com.sahayak.health.app.Voice
import com.sahayak.health.core.Assistant
import com.sahayak.health.core.AssistantStep
import com.sahayak.health.core.GateDecision
import com.sahayak.health.core.InstantAnswers
import com.sahayak.health.core.Lang
import com.sahayak.health.core.LabIntent
import com.sahayak.health.core.PromptBuilder
import com.sahayak.health.core.RedFlags
import com.sahayak.health.core.SpokenAnswer
import com.sahayak.health.core.StreamPeek
import com.sahayak.health.core.SymptomCare
import com.sahayak.health.core.Urgency
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * The assistant's home: the animated orb on top (tap it and speak), the
 * conversation below, and a text box for typing. The model proposes one tool
 * call; the safety gate decides; anything that calls someone or sets an alarm
 * shows a card with clear buttons first, which you can also answer by voice.
 */
class ChatScreen(
    private val activity: Activity,
    private val openSettings: () -> Unit,
    private val openLab: (LabIntent.Kind, Boolean) -> Unit,
) : Screen, Voice.Listener {
    private val skills = Skills(activity)
    private val main = Handler(Looper.getMainLooper())
    private val root = LinearLayout(activity)
    private val orb = OrbView(activity)
    private val agents = AgentStrip(activity)
    private val agentLine = TextView(activity)
    /** A step that opens another app, waiting until Healix is on screen again. */
    private var deferred: (() -> Unit)? = null
    private val caption = TextView(activity)
    private val scroll = ScrollView(activity)
    private val list = LinearLayout(activity)
    private val input = EditText(activity)
    private val actionButton = TextView(activity)
    val voice = Voice(activity, this)

    private var pendingAfterPermission: String? = null
    private var pendingAfterLoad: String? = null
    private var micAfterPermission = false
    private var lastFromVoice = false
    private var openCard: OpenCard? = null
    private var alertUntil = 0L

    /** A question card that is waiting for a tap or a spoken answer. */
    private inner class OpenCard(val ask: Prepared.Ask, val view: LinearLayout, val buttons: LinearLayout,
                                 val hindi: Boolean, val userText: String, val raw: String)

    override val view: View = root

    private fun dp(v: Int) = Ui.dp(activity, v)

    private val heroOrb = OrbView(activity)
    private val agentsPanel = LinearLayout(activity)
    private val welcome = ScrollView(activity)
    private val welcomeTitle = TextView(activity)
    private val welcomeSub = TextView(activity)
    private val chatArea = FrameLayout(activity)
    private var started = false
    private var partialView: TextView? = null
    private val hideAgents = Runnable { collapseAgents() }

    init {
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(CREAM)

        // --- compact top bar: logo, name and status, live orb, SOS, settings ----------
        val top = LinearLayout(activity)
        top.orientation = LinearLayout.HORIZONTAL
        top.setGravity(Gravity.CENTER_VERTICAL)
        top.setPadding(dp(14), dp(8), dp(6), dp(8))
        top.setBackgroundColor(CREAM)
        val logo = android.widget.ImageView(activity)
        logo.setImageResource(activity.resources.getIdentifier("healix_mark", "drawable", activity.packageName))
        logo.contentDescription = "Healix logo"
        top.addView(logo, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(10) })
        val titles = LinearLayout(activity)
        titles.orientation = LinearLayout.VERTICAL
        val title = TextView(activity)
        title.text = "Healix"
        title.textSize = 20f
        title.setTextColor(Ui.NAVY)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        titles.addView(title)
        caption.textSize = 13f
        caption.setTextColor(Ui.MUTED)
        caption.maxLines = 1
        caption.ellipsize = android.text.TextUtils.TruncateAt.END
        titles.addView(caption)
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // The orb lives on in the bar: it glows while listening, thinking and speaking.
        val orbHolder = FrameLayout(activity)
        orbHolder.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(Ui.NAVY) }
        orb.contentDescription = "Speak to Healix"
        orb.isClickable = true
        orb.setOnClickListener { onOrbTap() }
        orbHolder.addView(orb, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        top.addView(orbHolder, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(6) })
        val sos = TextView(activity)
        sos.text = "SOS"
        sos.textSize = 14f
        sos.setTextColor(Ui.DANGER)
        sos.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        sos.gravity = Gravity.CENTER
        sos.background = Ui.rounded(Ui.DANGER_LIGHT, 18, activity)
        sos.contentDescription = "Emergency help"
        sos.setOnClickListener { showEmergency(RedFlags.Match("emergency", mentalHealth = false), hindi = false, fromModel = true) }
        top.addView(sos, LinearLayout.LayoutParams(dp(56), dp(40)).apply { marginEnd = dp(2) })
        val gear = TextView(activity)
        gear.text = "⚙"
        gear.textSize = 22f
        gear.setTextColor(Ui.NAVY)
        gear.gravity = Gravity.CENTER
        gear.contentDescription = "Settings and tests"
        gear.setOnClickListener { openSettings() }
        top.addView(gear, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(top)
        val divider = View(activity)
        divider.setBackgroundColor(0x1A0B2A5B)
        root.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        // --- the agents at work: slides in while a task runs, then tucks away ---------
        agentsPanel.orientation = LinearLayout.VERTICAL
        agentsPanel.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFF061436.toInt(), 0xFF0B2A5B.toInt(), 0xFF123A72.toInt())).apply { setCornerRadius(dp(20).toFloat()) }
        agentsPanel.setPadding(dp(4), dp(6), dp(4), dp(8))
        agents.contentDescription = "Healix agents at work"
        agentsPanel.addView(agents, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(62)))
        agentLine.textSize = 13f
        agentLine.setTextColor(0xFFFFD2A6.toInt())
        agentLine.gravity = Gravity.CENTER
        agentLine.setPadding(dp(12), 0, dp(12), 0)
        agentsPanel.addView(agentLine)
        agentsPanel.visibility = View.GONE
        root.addView(agentsPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(12), dp(8), dp(12), 0) })
        agents.onChange = { a, line ->
            if (a == null) {
                main.removeCallbacks(hideAgents)
                main.postDelayed(hideAgents, 2200)
            } else {
                agentLine.text = if (Lang.isHindi(lastText)) "${a.emoji} ${a.label}: ${a.doingHi}" else "${a.emoji} $line"
                expandAgents()
            }
        }

        // --- the conversation, full height, with a welcome page before it starts -----
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(8), dp(16), dp(16))
        scroll.addView(list)
        scroll.isVerticalScrollBarEnabled = false
        scroll.isFillViewport = true
        chatArea.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        chatArea.addView(buildWelcome(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(chatArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(inputBar())

        voice.language = AppPrefs.voiceLanguage(activity)
        refresh()
    }

    // --- building blocks -------------------------------------------------------

    /** Before the first message: a branded card with the big orb, then big, easy suggestions. */
    private fun buildWelcome(): View {
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(12), dp(16), dp(16))
        val hero = LinearLayout(activity)
        hero.orientation = LinearLayout.VERTICAL
        hero.setGravity(Gravity.CENTER_HORIZONTAL)
        hero.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF061436.toInt(), 0xFF0B2A5B.toInt(), 0xFF123A72.toInt())).apply { setCornerRadius(dp(28).toFloat()) }
        hero.setPadding(dp(16), dp(4), dp(16), dp(20))
        heroOrb.contentDescription = "Tap to speak to Healix"
        heroOrb.isClickable = true
        heroOrb.setOnClickListener { onOrbTap() }
        hero.addView(heroOrb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)))
        welcomeTitle.textSize = 24f
        welcomeTitle.setTextColor(Color.WHITE)
        welcomeTitle.gravity = Gravity.CENTER
        welcomeTitle.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        hero.addView(welcomeTitle)
        welcomeSub.textSize = 15f
        welcomeSub.setTextColor(0xCCFFFFFF.toInt())
        welcomeSub.gravity = Gravity.CENTER
        welcomeSub.setPadding(0, dp(6), 0, 0)
        hero.addView(welcomeSub)
        col.addView(hero)

        val intro = TextView(activity)
        intro.text = "I can remind you about medicines, call your family, open apps, run free health checks with your phone's sensors, and more. " +
            "Hindi, English or Hinglish.\nमैं बीमारी नहीं बताती और दवाई नहीं बदलती।"
        intro.textSize = 16f
        intro.setTextColor(Ui.TEXT)
        intro.setLineSpacing(0f, 1.15f)
        intro.setPadding(dp(4), dp(16), dp(4), dp(6))
        col.addView(intro)

        val ideas = listOf(
            Triple("🩺", "Health checks", LAB_CHIP),
            Triple("💊", "BP medicine at 9 PM daily", "Remind me to take my BP medicine at 9 PM every day"),
            Triple("📞", "मम्मी को फ़ोन करो", "मम्मी को फ़ोन करो"),
            Triple("🕐", "Kitne baje hain?", "kitne baje hain?"),
            Triple("▶", "YouTube kholo", "YouTube kholo"),
            Triple("🤕", "I have a headache", "I have a headache"),
        )
        var row: LinearLayout? = null
        ideas.forEachIndexed { i, (emoji, label, command) ->
            if (i % 2 == 0) {
                row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(10) })
            }
            val card = LinearLayout(activity)
            card.orientation = LinearLayout.VERTICAL
            card.minimumHeight = dp(84)
            card.setPadding(dp(14), dp(12), dp(14), dp(12))
            val lab = command == LAB_CHIP
            card.background = if (lab) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF0B2A5B.toInt(), 0xFF1E5AA8.toInt()))
                .apply { setCornerRadius(dp(20).toFloat()) } else Ui.rounded(Color.WHITE, 20, activity, 0xFFEFE2D3.toInt())
            val e = TextView(activity); e.text = emoji; e.textSize = 22f
            card.addView(e)
            val l = TextView(activity)
            l.text = label
            l.textSize = 16f
            l.setTextColor(if (lab) Color.WHITE else Ui.TEXT)
            l.setPadding(0, dp(4), 0, 0)
            card.addView(l)
            card.contentDescription = label
            card.setOnClickListener {
                if (lab) { agents.reset(); agents.activate(AgentStrip.Agent.LAB); openLab(LabIntent.Kind.MENU, false) }
                else { lastFromVoice = false; submit(command) }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            if (i % 2 == 0) lp.marginEnd = dp(10)
            row!!.addView(card, lp)
        }
        val privacy = TextView(activity)
        privacy.text = "🔒  Runs on your phone · works offline · nothing leaves it"
        privacy.textSize = 13f
        privacy.setTextColor(Ui.MUTED)
        privacy.gravity = Gravity.CENTER
        privacy.setPadding(0, dp(16), 0, 0)
        col.addView(privacy)
        welcome.addView(col)
        welcome.isVerticalScrollBarEnabled = false
        welcome.setBackgroundColor(CREAM)
        return welcome
    }

    /** The first message hides the welcome page; the chat gets the whole screen. */
    private fun startConversation() {
        if (started) return
        started = true
        welcome.animate().alpha(0f).translationY(-dp(24).toFloat()).setDuration(220)
            .withEndAction { welcome.visibility = View.GONE }.start()
    }

    private fun expandAgents() {
        main.removeCallbacks(hideAgents)
        if (agentsPanel.visibility == View.VISIBLE) return
        agentsPanel.visibility = View.VISIBLE
        agentsPanel.alpha = 0f
        agentsPanel.translationY = -dp(12).toFloat()
        agentsPanel.animate().alpha(1f).translationY(0f).setInterpolator(Ui.decelerate(2f)).setDuration(240).start()
    }

    private fun collapseAgents() {
        if (agentsPanel.visibility != View.VISIBLE) return
        agentsPanel.animate().alpha(0f).translationY(-dp(12).toFloat()).setDuration(200)
            .withEndAction { agentsPanel.visibility = View.GONE }.start()
    }

    private fun inputBar(): View {
        val outer = LinearLayout(activity)
        outer.setPadding(dp(12), dp(6), dp(12), dp(12))
        outer.setBackgroundColor(CREAM)
        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setGravity(Gravity.CENTER_VERTICAL)
        bar.background = Ui.rounded(Color.WHITE, 30, activity, 0xFFE6D6C4.toInt())
        bar.elevation = dp(2).toFloat()
        bar.setPadding(dp(6), dp(6), dp(6), dp(6))
        val labButton = TextView(activity)
        labButton.text = "🩺"
        labButton.textSize = 20f
        labButton.gravity = Gravity.CENTER
        labButton.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(0xFFEEF2FA.toInt()) }
        labButton.contentDescription = "Health checks"
        labButton.setOnClickListener { agents.reset(); agents.activate(AgentStrip.Agent.LAB); openLab(LabIntent.Kind.MENU, false) }
        bar.addView(labButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        input.hint = "Message Healix · हिंदी या English"
        input.textSize = 18f
        input.setTextColor(Ui.TEXT)
        input.setHintTextColor(0xFF7A8582.toInt())
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.maxLines = 4
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        input.setHorizontallyScrolling(false)
        input.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) { onAction(); true } else false
        }
        input.background = null
        input.setPadding(dp(12), dp(10), dp(8), dp(10))
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { paintActionButton() }
        })
        bar.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        actionButton.gravity = Gravity.CENTER
        actionButton.textSize = 22f
        actionButton.setTextColor(Color.WHITE)
        actionButton.setOnClickListener { onAction() }
        bar.addView(actionButton, LinearLayout.LayoutParams(dp(52), dp(52)))
        outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        paintActionButton()
        return outer
    }

    private fun paintActionButton() {
        val busy = EngineHolder.busy && EngineHolder.engine != null
        val typing = input.text.toString().isNotBlank()
        actionButton.text = when {
            busy -> "■"
            voice.listening -> "●"
            typing -> "➤"
            else -> "🎤"
        }
        actionButton.contentDescription = when {
            busy -> "Stop"
            typing -> "Send"
            else -> "Speak"
        }
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            if (voice.listening) intArrayOf(0xFFFF9A3C.toInt(), 0xFFF2620C.toInt())
            else intArrayOf(0xFF2EAD4B.toInt(), 0xFF1B7A33.toInt()))
        g.setShape(GradientDrawable.OVAL)
        actionButton.background = g
    }

    // --- state on screen ----------------------------------------------------------

    override fun refresh() {
        paintActionButton()
        val pct = EngineHolder.loadPercent
        orb.progress = maxOf(pct, 0)
        heroOrb.progress = maxOf(pct, 0)
        updateOrb()
        if (!voice.listening && !voice.speaking && EngineHolder.engine != null && pendingAfterLoad != null && !EngineHolder.busy) {
            val text = pendingAfterLoad!!
            pendingAfterLoad = null
            handle(text)
        }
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
            OrbView.Mode.LISTENING -> setCaption("Listening… · सुन रही हूँ", "Speak now · अब बोलिए")
            OrbView.Mode.LOADING -> setCaption("Getting ready… ${EngineHolder.loadPercent}%", "Getting ready… ${EngineHolder.loadPercent}% · first start takes a little longer")
            OrbView.Mode.THINKING -> setCaption("Thinking… · सोच रही हूँ", "")
            OrbView.Mode.SPEAKING -> setCaption("Speaking · tap the orb to stop", "")
            OrbView.Mode.ALERT -> {}
            else -> if (EngineHolder.engine == null) {
                setCaption("Add a model: ⚙ Settings, then Setup", "Add a model to begin: ⚙ Settings, then Setup")
            } else {
                setCaption("● Ready · works offline", "Tap the orb and speak · बोलने के लिए गोले को छुएँ")
            }
        }
    }

    /** [status] goes under the name in the top bar; [hint] under the greeting before the chat starts. */
    private fun setCaption(status: String, hint: String) {
        if (caption.text.toString() != status) {
            caption.text = status
            caption.alpha = 0f
            caption.animate().alpha(1f).setDuration(200).start()
        }
        if (hint.isNotEmpty()) welcomeSub.text = hint
    }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 4..11 -> "Suprabhat! 🙏"
            in 12..16 -> "Namaste! 🙏"
            in 17..20 -> "Shubh sandhya! 🙏"
            else -> "Namaste! 🙏"
        } + "\nHow can I help?"
    }

    // --- input ---------------------------------------------------------------------

    private fun onAction() {
        when {
            EngineHolder.busy && EngineHolder.engine != null -> EngineHolder.stop()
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
        orb.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).withEndAction {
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
        agents.reset(); agents.activate(AgentStrip.Agent.LISTENER)
        updateOrb(); paintActionButton()
        // A faint bubble on your side shows the words as they're heard.
        if (started) {
            removePartial()
            val t = TextView(activity)
            t.text = "…"
            t.textSize = 18f
            t.setTextColor(Ui.MUTED)
            t.background = Ui.rounded(0x66FFE9D6, 20, activity, 0xFFF3CDAA.toInt())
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
        agents.reset()
        removePartial()
        updateOrb(); paintActionButton()
        if (started) botBubble(message) else welcomeSub.text = message
    }

    override fun onSpeakStart() { updateOrb() }

    override fun onVoiceHelp(message: String, settingsAction: String, buttonLabel: String) {
        startConversation()
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.background = Ui.rounded(0xFFFFF1E0.toInt(), 20, activity, 0xFFF3CDAA.toInt())
        box.setPadding(dp(16), dp(12), dp(16), dp(12))
        val c = Column(activity, box)
        c.text("🔈  " + message, 16f)
        c.button(buttonLabel, primary = false) {
            try {
                activity.startActivity(android.content.Intent(settingsAction))
            } catch (t: Throwable) {
                try { activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) } catch (_: Throwable) {}
            }
        }
        addAnimated(box, mine = false, full = true)
    }

    override fun onSpeakDone() {
        updateOrb()
        // Hands-free: after reading out a question card, listen for the answer.
        if (openCard != null && lastFromVoice && AppPrefs.handsFree(activity)) startListening()
    }

    private fun say(text: String, hindi: Boolean) {
        // Healix only speaks while it's on screen; in the background a notification says it.
        if (AppPrefs.speak(activity) && Background.visible) voice.speak(text, hindi)
    }

    // --- handling one command --------------------------------------------------------

    private fun submit(text: String) {
        startConversation()
        userBubble(text)
        maybeAskNotifications()
        // A question card is open: the words may be its answer.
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
            SpokenAnswer.Result.Unknown -> {
                // Something new: close the card and treat it as a fresh command.
                cancelCard(card, quiet = true)
                false
            }
        }
    }

    private var lastText = ""

    private fun handle(text: String) {
        val hindi = Lang.isHindi(text)
        lastText = text
        agents.reset()
        if (lastFromVoice) agents.set(AgentStrip.Agent.LISTENER, AgentStrip.State.DONE)
        agents.activate(AgentStrip.Agent.TRIAGE)
        // Red-flag words go straight to the emergency card, with or without a model.
        RedFlags.check(text)?.let { agents.finishAll(); showEmergency(it, hindi, fromModel = false); trace(); return }
        LabIntent.match(text)?.let { kind ->
            agents.activate(AgentStrip.Agent.PLANNER)
            agents.activate(AgentStrip.Agent.LAB)
            val msg = Lang.t(hindi, "Opening the health check. These are wellness estimates from your phone's sensors, not medical tests.",
                "स्वास्थ्य जाँच खोल रही हूँ। ये फ़ोन के सेंसर से सेहत के अंदाज़े हैं, मेडिकल टेस्ट नहीं।")
            botBubble(msg)
            say(msg, hindi)
            main.postDelayed({ openLab(kind, hindi) }, 500)
            return
        }
        // An everyday symptom gets calm advice straight away (the emergency card is for red flags).
        SymptomCare.match(text)?.let { kind ->
            if (!Urgency.urgent(text)) {
                agents.activate(AgentStrip.Agent.PLANNER); agents.activate(AgentStrip.Agent.SAFETY)
                val advice = SymptomCare.advice(kind, hindi)
                botBubble(advice)
                say(advice.substringBefore("\n\n"), hindi)
                agents.finishAll(); trace()
                return
            }
        }
        InstantAnswers.match(text)?.let { kind ->
            agents.activate(AgentStrip.Agent.PLANNER); agents.activate(AgentStrip.Agent.ACTION)
            instantAnswer(kind, hindi)
            agents.finishAll(); trace()
            return
        }
        if (EngineHolder.engine == null) {
            if (EngineHolder.loadPercent >= 0) {
                pendingAfterLoad = text
                botBubble(Lang.t(hindi, "I'm still getting ready. I'll do this as soon as I am.",
                    "मैं अभी तैयार हो रही हूँ। तैयार होते ही यह कर दूँगी।"))
            } else {
                botBubble("The model isn't loaded yet. Open ⚙ Settings, then Setup, to add it.")
            }
            return
        }

        val thinking = thinkingBubble()
        val sb = StringBuilder()
        var streaming: TextView? = null
        agents.activate(AgentStrip.Agent.PLANNER)
        Background.begin(Lang.t(hindi, "Working on: \u201c$text\u201d", "काम चल रहा है: \u201c$text\u201d"))
        outcome = null; outcomeNeedsYou = false
        EngineHolder.run({ e ->
            Assistant(e).handle(text) { piece ->
                sb.append(piece)
                val partial = sb.toString()
                StreamPeek.replyText(partial)?.let { words ->
                    EngineHolder.postToMain {
                        if (streaming == null && words.isNotEmpty()) {
                            list.removeView(thinking.view)
                            thinking.stop()
                            streaming = botBubble("", animate = true)
                        }
                        streaming?.text = words
                        scrollDown()
                    }
                }
                true
            }
        }) { r ->
            thinking.stop()
            list.removeView(thinking.view)
            r.onFailure {
                val m = Lang.t(hindi, "Something went wrong: ${it.message}", "कुछ गड़बड़ हो गई: ${it.message}")
                botBubble(m); outcome = m
            }
            r.onSuccess { step -> onStep(text, hindi, step, streaming) }
            if (openCard == null) agents.finishAll()
            trace()
            Background.end(outcome ?: streaming?.text?.toString(), outcomeNeedsYou)
            refresh()
            scrollDown()
        }
        refresh()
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

    private fun onStep(text: String, hindi: Boolean, step: AssistantStep, streamed: TextView?) {
        val format = PromptBuilder.format.name
        agents.activate(AgentStrip.Agent.SAFETY)
        when (step) {
            is AssistantStep.Emergency -> showEmergency(step.match, hindi, fromModel = false)
            is AssistantStep.NotUnderstood -> {
                TrainingLog.append(activity, text, step.raw, "not_understood", format)
                val msg = Lang.t(hindi, "Sorry, I didn't understand. Try saying it another way, like the examples below.",
                    "माफ़ कीजिए, समझ नहीं आया। नीचे दिए उदाहरणों की तरह फिर से बोलिए।")
                botBubble(msg)
                say(msg, hindi)
                outcome = msg
                details(step.raw, step.stats.tokensPerSecond, step.stats.timeToFirstTokenMs)
            }
            is AssistantStep.Proposed -> {
                details(step.raw, step.stats.tokensPerSecond, step.stats.timeToFirstTokenMs)
                act(text, hindi, step, streamed)
            }
        }
    }

    private fun act(text: String, hindi: Boolean, step: AssistantStep.Proposed, streamed: TextView?) {
        val format = PromptBuilder.format.name
        if (step.decision is GateDecision.Block) TrainingLog.append(activity, text, step.raw, "blocked", format)
        when (val p = skills.prepare(step.decision, text, hindi)) {
            is Prepared.RunNow -> {
                if (step.decision !is GateDecision.Block) TrainingLog.append(activity, text, step.raw, "approved", format)
                agents.activate(AgentStrip.Agent.ACTION)
                val go = {
                    val result = p.run()
                    if (streamed != null) streamed.text = result else botBubble(result)
                    say(result, hindi || Lang.isHindi(result))
                    result
                }
                if (Background.visible) outcome = go()
                else {
                    // Android doesn't let an app open other apps from the background,
                    // so the last step waits until Healix is on screen again.
                    deferred = { go() }
                    outcome = Lang.t(hindi, "Ready: \u201c$text\u201d. Open Healix to finish.", "तैयार: \u201c$text\u201d। पूरा करने के लिए Healix खोलें।")
                    outcomeNeedsYou = true
                }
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
            is Prepared.ShowEmergency -> {
                TrainingLog.append(activity, text, step.raw, "approved", format)
                showEmergency(RedFlags.Match(text, mentalHealth = false), hindi, fromModel = true)
            }
            is Prepared.Ask -> {
                showCard(p, hindi, text, step.raw)
                outcome = "${p.title}. ${p.detail}"
                outcomeNeedsYou = true
            }
        }
    }

    /** Called by MainActivity after the contacts permission prompt. */
    fun onContactsPermission(granted: Boolean) {
        val text = pendingAfterPermission ?: return
        pendingAfterPermission = null
        if (granted) handle(text) else botBubble("Without contacts I can't call anyone. You can allow it later in the phone's Settings.")
    }

    // --- question cards ------------------------------------------------------------------

    private fun showCard(ask: Prepared.Ask, hindi: Boolean, userText: String, raw: String) {
        openCard?.let { cancelCard(it, quiet = true) }
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.background = Ui.rounded(Color.WHITE, 22, activity, 0xFFF0D9C2.toInt())
        box.elevation = dp(3).toFloat()
        box.setPadding(dp(18), dp(16), dp(18), dp(14))

        val head = LinearLayout(activity)
        head.orientation = LinearLayout.HORIZONTAL
        head.setGravity(Gravity.CENTER_VERTICAL)
        val icon = TextView(activity)
        icon.text = ask.icon
        icon.textSize = 26f
        icon.gravity = Gravity.CENTER
        icon.background = Ui.rounded(Ui.ACCENT_LIGHT, 24, activity)
        head.addView(icon, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titleBox = LinearLayout(activity)
        titleBox.orientation = LinearLayout.VERTICAL
        titleBox.setPadding(dp(12), 0, 0, 0)
        val t = TextView(activity)
        t.text = ask.title
        t.textSize = 21f
        t.setTextColor(Ui.TEXT)
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        titleBox.addView(t)
        val d = TextView(activity)
        d.text = ask.detail
        d.textSize = 16f
        d.setTextColor(Ui.MUTED)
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
        cancel.textSize = 18f
        cancel.setTextColor(Ui.MUTED)
        cancel.gravity = Gravity.CENTER
        cancel.setPadding(0, dp(12), 0, dp(6))
        cancel.setOnClickListener { cancelCard(card) }
        buttons.addView(cancel)
        box.addView(buttons)

        addAnimated(box, mine = false, full = true)
        openCard = card
        val spoken = if (ask.icon == "💊") "${ask.title}. ${ask.detail}" else ask.title
        say(spoken, hindi)
    }

    private fun buttonLp(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56))
        lp.topMargin = dp(8)
        return lp
    }

    private fun bigButton(label: String, primary: Boolean, onClick: () -> Unit): TextView {
        val b = TextView(activity)
        b.text = label
        b.textSize = 19f
        b.gravity = Gravity.CENTER
        b.maxLines = 1
        b.setTextColor(if (primary) Color.WHITE else Ui.ACCENT)
        b.background = if (primary) {
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFF2EAD4B.toInt(), 0xFF1B7A33.toInt()))
                .apply { setCornerRadius(dp(28).toFloat()) }
        } else Ui.rounded(Color.WHITE, 28, activity, Ui.ACCENT)
        b.setOnClickListener { onClick() }
        return b
    }

    private fun choose(card: OpenCard, label: String, run: () -> String) {
        if (openCard !== card) return
        openCard = null
        voice.cancelListening()
        TrainingLog.append(activity, card.userText, card.raw, "approved", PromptBuilder.format.name)
        closeCard(card, "✓  $label", Ui.ACCENT)
        agents.activate(AgentStrip.Agent.ACTION)
        val result = run()
        agents.finishAll()
        botBubble(result)
        say(result, card.hindi)
    }

    private fun cancelCard(card: OpenCard, quiet: Boolean = false) {
        if (openCard !== card) return
        openCard = null
        voice.cancelListening()
        TrainingLog.append(activity, card.userText, card.raw, "declined", PromptBuilder.format.name)
        closeCard(card, Lang.t(card.hindi, "Cancelled", "रद्द किया"), Ui.MUTED)
        agents.finishAll()
        if (!quiet) {
            botBubble(card.ask.cancelMessage)
            say(card.ask.cancelMessage, card.hindi)
        }
    }

    private fun closeCard(card: OpenCard, note: String, color: Int) {
        card.buttons.removeAllViews()
        val n = TextView(activity)
        n.text = note
        n.textSize = 16f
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
        c.text(heading, 21f, bold = true, color = Ui.DANGER)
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
        c.text(body, 17f)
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

    // --- bubbles ----------------------------------------------------------------------------------

    private fun details(raw: String, tps: Double, ttftMs: Double) {
        if (!AppPrefs.showDetails(activity)) return
        val t = TextView(activity)
        t.text = "model: ${raw.trim().take(160)}   ·   ${(ttftMs / 1000).f1()} s to first word, ${tps.f1()} tokens/s"
        t.textSize = 11f
        t.setTextColor(Ui.MUTED)
        t.typeface = Typeface.MONOSPACE
        list.addView(t)
    }

    private fun userBubble(text: String) {
        val t = TextView(activity)
        t.text = text
        t.textSize = 18f
        t.setTextColor(Ui.TEXT)
        t.setLineSpacing(0f, 1.1f)
        t.background = GradientDrawable().apply {
            setColor(0xFFFFE6CF.toInt())
            setCornerRadii(floatArrayOf(r(20), r(20), r(20), r(20), r(6), r(6), r(20), r(20)))
        }
        t.setPadding(dp(16), dp(10), dp(16), dp(10))
        addAnimated(t, mine = true)
    }

    private fun botBubble(text: String, animate: Boolean = true): TextView {
        val t = TextView(activity)
        t.text = text
        // Like a clean assistant app: Healix's words sit on the page, no bubble, easy to read.
        t.textSize = 18f
        t.setTextColor(Ui.TEXT)
        t.setLineSpacing(0f, 1.2f)
        t.setTextIsSelectable(true)
        t.setPadding(dp(4), dp(6), dp(4), dp(2))
        if (lastBotHeader !== list.getChildAt(list.childCount - 1)) {
            // A small "Healix" label with the mark starts each reply.
            val h = TextView(activity)
            h.text = "✚  Healix"
            h.textSize = 13f
            h.setTextColor(Ui.ACCENT)
            h.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            h.setPadding(dp(4), dp(14), 0, 0)
            list.addView(h)
        }
        addAnimated(t, mine = false, full = true, animate = animate)
        lastBotHeader = t
        return t
    }

    private fun r(v: Int) = dp(v).toFloat()
    private var lastBotHeader: View? = null

    private inner class Thinking(val view: TextView) {
        private var running = true
        private var n = 0
        private val tick = object : Runnable {
            override fun run() {
                if (!running) return
                n = (n + 1) % 4
                view.text = "  " + "●".repeat(n).padEnd(3, '○') + "  "
                main.postDelayed(this, 280)
            }
        }
        init { main.post(tick) }
        fun stop() { running = false }
    }

    private fun thinkingBubble(): Thinking {
        val t = TextView(activity)
        t.textSize = 16f
        t.setTextColor(Ui.ACCENT)
        t.setPadding(dp(4), dp(14), dp(14), dp(6))
        addAnimated(t, mine = false)
        return Thinking(t)
    }

    private fun addAnimated(v: View, mine: Boolean, full: Boolean = false, animate: Boolean = true) {
        val lp = LinearLayout.LayoutParams(
            if (full) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        lp.topMargin = dp(10)
        lp.gravity = if (mine) Gravity.END else Gravity.START
        if (!full) { if (mine) lp.marginStart = dp(48) else lp.marginEnd = dp(48) }
        list.addView(v, lp)
        if (animate) {
            v.alpha = 0f
            v.translationY = dp(18).toFloat()
            v.scaleX = 0.97f
            v.scaleY = 0.97f
            v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setInterpolator(Ui.decelerate(1.6f)).setDuration(320).start()
        }
        scrollDown()
    }

    private fun scrollDown() = scroll.post { scroll.smoothScrollTo(0, list.height) }

    fun onPause() {
        voice.cancelListening()
        voice.stopSpeaking()
        updateOrb(); paintActionButton()
    }

    fun onDestroy() { voice.shutdown() }

    /** Healix is on screen again: finish any step that had to wait. */
    fun onResume() {
        Background.cancelDone()
        deferred?.let { deferred = null; it() }
    }

    /** A health check started or ended on the lab screen. */
    fun labBusy(busy: Boolean, line: String) {
        if (busy) {
            agents.reset(); agents.activate(AgentStrip.Agent.LAB)
            if (line.isNotEmpty()) agentLine.text = "🩺 $line"
        } else agents.finishAll()
    }

    /** A question handed over from a health check result. */
    fun ask(text: String) {
        lastFromVoice = false
        submit(text)
    }

    /** "👂 → 🚑 → 🧠 → 🛡 → ⚙" under the answer: which agents handled it. */
    private fun trace() {
        val path = agents.trace()
        if (path.count { it == '→' } < 1) return
        val t = TextView(activity)
        t.text = "$path  ·  " + Lang.t(Lang.isHindi(lastText), "handled by Healix agents", "Healix एजेंट्स ने संभाला")
        t.textSize = 11f
        t.setTextColor(Ui.MUTED)
        t.setPadding(dp(8), dp(2), 0, dp(4))
        list.addView(t)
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
        private const val CREAM = 0xFFFFF8F0.toInt()
        private const val LAB_CHIP = "#lab"
        fun granted(results: IntArray) = results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED
    }
}
