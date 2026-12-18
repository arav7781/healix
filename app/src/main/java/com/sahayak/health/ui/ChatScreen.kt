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
import com.sahayak.health.core.PromptBuilder
import com.sahayak.health.core.RedFlags
import com.sahayak.health.core.SpokenAnswer
import com.sahayak.health.core.StreamPeek
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * The assistant's home: the animated orb on top (tap it and speak), the
 * conversation below, and a text box for typing. The model proposes one tool
 * call; the safety gate decides; anything that calls someone or sets an alarm
 * shows a card with clear buttons first, which you can also answer by voice.
 */
class ChatScreen(private val activity: Activity, private val openSettings: () -> Unit) : Screen, Voice.Listener {
    private val skills = Skills(activity)
    private val main = Handler(Looper.getMainLooper())
    private val root = LinearLayout(activity)
    private val orb = OrbView(activity)
    private val caption = TextView(activity)
    private val subCaption = TextView(activity)
    private val modelChip = TextView(activity)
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

    init {
        root.orientation = LinearLayout.VERTICAL
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF061436.toInt(), 0xFF0B2A5B.toInt(), 0xFF123A72.toInt()),
        )

        // --- top bar -----------------------------------------------------------
        val top = LinearLayout(activity)
        top.orientation = LinearLayout.HORIZONTAL
        top.setGravity(Gravity.CENTER_VERTICAL)
        top.setPadding(dp(20), dp(14), dp(12), dp(0))
        val logo = android.widget.ImageView(activity)
        logo.setImageResource(activity.resources.getIdentifier("healix_mark", "drawable", activity.packageName))
        logo.contentDescription = "Healix logo"
        logo.elevation = dp(4).toFloat()
        top.addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(12) })
        val titles = LinearLayout(activity)
        titles.orientation = LinearLayout.VERTICAL
        val title = TextView(activity)
        title.text = "Healix"
        title.textSize = 24f
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        title.letterSpacing = 0.02f
        titles.addView(title)
        val tag = TextView(activity)
        tag.text = "Your health. Our care. · offline"
        tag.textSize = 13f
        tag.setTextColor(0xB3FFFFFF.toInt())
        titles.addView(tag)
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modelChip.textSize = 12f
        modelChip.setTextColor(Color.WHITE)
        modelChip.background = Ui.rounded(0x33FFFFFF, 14, activity)
        modelChip.setPadding(dp(10), dp(5), dp(10), dp(5))
        top.addView(modelChip)
        val gear = TextView(activity)
        gear.text = "⚙"
        gear.textSize = 24f
        gear.setTextColor(Color.WHITE)
        gear.gravity = Gravity.CENTER
        gear.contentDescription = "Settings and tests"
        gear.setOnClickListener { openSettings() }
        top.addView(gear, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(top)

        // --- orb and captions --------------------------------------------------
        val orbBox = FrameLayout(activity)
        orb.contentDescription = "Tap to speak"
        orb.isClickable = true
        orb.setOnClickListener { onOrbTap() }
        orbBox.addView(orb, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(orbBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210)))

        caption.textSize = 21f
        caption.setTextColor(Color.WHITE)
        caption.gravity = Gravity.CENTER
        caption.setPadding(dp(24), 0, dp(24), 0)
        caption.maxLines = 3
        root.addView(caption)
        subCaption.textSize = 14f
        subCaption.setTextColor(0xB3FFFFFF.toInt())
        subCaption.gravity = Gravity.CENTER
        subCaption.setPadding(dp(24), dp(2), dp(24), dp(12))
        root.addView(subCaption)

        // --- the conversation sheet -------------------------------------------
        val sheet = LinearLayout(activity)
        sheet.orientation = LinearLayout.VERTICAL
        val sheetBg = GradientDrawable()
        sheetBg.setColor(0xFFFFF8F0.toInt())
        val r = dp(28).toFloat()
        sheetBg.setCornerRadii(floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f))
        sheet.background = sheetBg
        sheet.elevation = dp(8).toFloat()

        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(14), dp(14), dp(14), dp(8))
        scroll.addView(list)
        scroll.isVerticalScrollBarEnabled = false
        sheet.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        sheet.addView(quickActions())
        sheet.addView(inputBar())
        root.addView(sheet, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        voice.language = AppPrefs.voiceLanguage(activity)
        greet()
        refresh()
    }

    // --- building blocks -------------------------------------------------------

    private fun quickActions(): View {
        val chipsScroll = HorizontalScrollView(activity)
        chipsScroll.isHorizontalScrollBarEnabled = false
        val chips = LinearLayout(activity)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.setPadding(dp(12), dp(2), dp(12), dp(6))
        val actions = listOf(
            "💊  BP medicine at 9 PM daily" to "Remind me to take my BP medicine at 9 PM every day",
            "📞  मम्मी को फ़ोन करो" to "मम्मी को फ़ोन करो",
            "▶  YouTube kholo" to "YouTube kholo",
            "🕐  Kitne baje hain?" to "kitne baje hain?",
            "🆘  Emergency" to "",
        )
        actions.forEach { (label, command) ->
            val c = TextView(activity)
            c.text = label
            c.textSize = 15f
            val emergency = command.isEmpty()
            c.setTextColor(if (emergency) Ui.DANGER else Ui.ACCENT)
            c.background = Ui.rounded(if (emergency) Ui.DANGER_LIGHT else Ui.ACCENT_LIGHT, 18, activity)
            c.setPadding(dp(14), dp(10), dp(14), dp(10))
            c.setOnClickListener {
                if (emergency) {
                    showEmergency(RedFlags.Match("emergency", mentalHealth = false), hindi = false, fromModel = true)
                } else {
                    lastFromVoice = false
                    submit(command)
                }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginEnd = dp(8)
            chips.addView(c, lp)
        }
        chipsScroll.addView(chips)
        return chipsScroll
    }

    private fun inputBar(): View {
        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setGravity(Gravity.CENTER_VERTICAL)
        bar.setPadding(dp(12), dp(4), dp(12), dp(12))
        input.hint = "Type or tap the mic · हिंदी या English"
        input.textSize = 18f
        input.setTextColor(Ui.TEXT)
        input.setHintTextColor(0xFF8A9592.toInt())
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        input.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) { onAction(); true } else false
        }
        input.background = Ui.rounded(Color.WHITE, 28, activity, 0xFFF0D9C2.toInt())
        input.setPadding(dp(18), dp(14), dp(18), dp(14))
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { paintActionButton() }
        })
        bar.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        actionButton.gravity = Gravity.CENTER
        actionButton.textSize = 24f
        actionButton.setTextColor(Color.WHITE)
        actionButton.elevation = dp(4).toFloat()
        actionButton.setOnClickListener { onAction() }
        val lp = LinearLayout.LayoutParams(dp(60), dp(60))
        lp.marginStart = dp(10)
        bar.addView(actionButton, lp)
        paintActionButton()
        return bar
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
        modelChip.text = when {
            pct >= 0 -> "Loading $pct%"
            EngineHolder.engine != null -> "● Ready"
            else -> "No model"
        }
        orb.progress = maxOf(pct, 0)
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
        if (voice.listening) return   // the live transcript owns the caption
        when (orb.mode) {
            OrbView.Mode.LOADING -> setCaption("Getting ready… ${EngineHolder.loadPercent}%", "तैयार हो रही हूँ · first start takes a little longer")
            OrbView.Mode.THINKING -> setCaption("Thinking…", "सोच रही हूँ")
            OrbView.Mode.SPEAKING -> {}
            OrbView.Mode.ALERT -> {}
            else -> if (EngineHolder.engine == null) {
                setCaption("Add a model to begin", "Open ⚙ Settings, then Setup")
            } else {
                setCaption(greeting(), "Tap the orb and speak · बोलने के लिए गोले को छुएँ")
            }
        }
    }

    private fun setCaption(main: String, sub: String) {
        if (caption.text.toString() != main) {
            caption.text = main
            caption.alpha = 0f
            caption.animate().alpha(1f).setDuration(220).start()
        }
        subCaption.text = sub
    }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 4..11 -> "Suprabhat! 🙏 How can I help?"
            in 12..16 -> "Namaste! 🙏 How can I help?"
            in 17..20 -> "Shubh sandhya! 🙏 How can I help?"
            else -> "Namaste! 🙏 How can I help?"
        }
    }

    private fun greet() {
        botBubble("Namaste! I'm Healix, your health companion. I can remind you about medicines, call your family, open apps and tell the time. " +
            "Speak in Hindi, English or Hinglish.\n\nमैं दवाई की याद दिला सकती हूँ, परिवार को फ़ोन लगा सकती हूँ और ऐप खोल सकती हूँ। " +
            "मैं बीमारी नहीं बताती और दवाई नहीं बदलती।", animate = false)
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
        setCaption("Listening…", "सुन रही हूँ · speak now")
        updateOrb(); paintActionButton()
    }

    override fun onLevel(level: Float) { orb.setLevel(level) }

    override fun onPartial(text: String) {
        caption.text = text
        subCaption.text = "…"
    }

    override fun onHeard(text: String) {
        updateOrb(); paintActionButton()
        lastFromVoice = true
        submit(text)
    }

    override fun onListenError(message: String) {
        updateOrb(); paintActionButton()
        setCaption(message, "Tap the orb to try again · फिर से कोशिश करें")
    }

    override fun onSpeakStart() { updateOrb() }

    override fun onSpeakDone() {
        updateOrb()
        // Hands-free: after reading out a question card, listen for the answer.
        if (openCard != null && lastFromVoice && AppPrefs.handsFree(activity)) startListening()
    }

    private fun say(text: String, hindi: Boolean) {
        if (AppPrefs.speak(activity)) voice.speak(text, hindi)
    }

    // --- handling one command --------------------------------------------------------

    private fun submit(text: String) {
        userBubble(text)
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

    private fun handle(text: String) {
        val hindi = Lang.isHindi(text)
        // Red-flag words go straight to the emergency card, with or without a model.
        RedFlags.check(text)?.let { showEmergency(it, hindi, fromModel = false); return }
        InstantAnswers.match(text)?.let { kind -> instantAnswer(kind, hindi); return }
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
            r.onFailure { botBubble(Lang.t(hindi, "Something went wrong: ${it.message}", "कुछ गड़बड़ हो गई: ${it.message}")) }
            r.onSuccess { step -> onStep(text, hindi, step, streaming) }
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

    private fun onStep(text: String, hindi: Boolean, step: AssistantStep, streamed: TextView?) {
        val format = PromptBuilder.format.name
        when (step) {
            is AssistantStep.Emergency -> showEmergency(step.match, hindi, fromModel = false)
            is AssistantStep.NotUnderstood -> {
                TrainingLog.append(activity, text, step.raw, "not_understood", format)
                val msg = Lang.t(hindi, "Sorry, I didn't understand. Try saying it another way, like the examples below.",
                    "माफ़ कीजिए, समझ नहीं आया। नीचे दिए उदाहरणों की तरह फिर से बोलिए।")
                botBubble(msg)
                say(msg, hindi)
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
                val result = p.run()
                if (streamed != null) streamed.text = result else botBubble(result)
                say(result, hindi || Lang.isHindi(result))
            }
            is Prepared.Failed -> { botBubble(p.message); say(p.message, hindi) }
            is Prepared.NeedsContactsPermission -> {
                pendingAfterPermission = text
                val msg = Lang.t(hindi, "To call someone I need to see your contacts. Please allow it.",
                    "फ़ोन लगाने के लिए मुझे आपके संपर्क देखने होंगे। कृपया अनुमति दें।")
                botBubble(msg)
                activity.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQUEST_CONTACTS)
            }
            is Prepared.ShowEmergency -> {
                TrainingLog.append(activity, text, step.raw, "approved", format)
                showEmergency(RedFlags.Match(text, mentalHealth = false), hindi, fromModel = true)
            }
            is Prepared.Ask -> showCard(p, hindi, text, step.raw)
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
        val result = run()
        botBubble(result)
        say(result, card.hindi)
    }

    private fun cancelCard(card: OpenCard, quiet: Boolean = false) {
        if (openCard !== card) return
        openCard = null
        voice.cancelListening()
        TrainingLog.append(activity, card.userText, card.raw, "declined", PromptBuilder.format.name)
        closeCard(card, Lang.t(card.hindi, "Cancelled", "रद्द किया"), Ui.MUTED)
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
        t.textSize = 19f
        t.setTextColor(Color.WHITE)
        t.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFFFF8A2A.toInt(), 0xFFE8620E.toInt()))
            .apply { setCornerRadii(floatArrayOf(r(22), r(22), r(22), r(22), r(6), r(6), r(22), r(22))) }
        t.setPadding(dp(16), dp(11), dp(16), dp(11))
        addAnimated(t, mine = true)
    }

    private fun botBubble(text: String, animate: Boolean = true): TextView {
        val t = TextView(activity)
        t.text = text
        t.textSize = 19f
        t.setTextColor(Ui.TEXT)
        t.setLineSpacing(0f, 1.12f)
        t.setTextIsSelectable(true)
        t.background = GradientDrawable().apply {
            setColor(0xFFEEF2FA.toInt())
            setCornerRadii(floatArrayOf(r(6), r(6), r(22), r(22), r(22), r(22), r(22), r(22)))
        }
        t.setPadding(dp(16), dp(11), dp(16), dp(11))
        addAnimated(t, mine = false, animate = animate)
        return t
    }

    private fun r(v: Int) = dp(v).toFloat()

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
        t.background = Ui.rounded(0xFFEEF2FA.toInt(), 22, activity)
        t.setPadding(dp(14), dp(10), dp(14), dp(10))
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

    companion object {
        const val REQUEST_CONTACTS = 42
        const val REQUEST_MIC = 43
        fun granted(results: IntArray) = results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED
    }
}
