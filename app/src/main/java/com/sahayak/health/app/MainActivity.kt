package com.sahayak.health.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.sahayak.health.core.LabIntent
import com.sahayak.health.ui.ChatScreen
import com.sahayak.health.ui.Fx
import com.sahayak.health.ui.HomeScreen
import com.sahayak.health.ui.Ic
import com.sahayak.health.ui.IconView
import com.sahayak.health.ui.Icons
import com.sahayak.health.ui.LabScreen
import com.sahayak.health.ui.Onboarding
import com.sahayak.health.ui.Screen
import com.sahayak.health.ui.SetupScreen
import com.sahayak.health.ui.SpeedScreen
import com.sahayak.health.ui.SymptomFlow
import com.sahayak.health.ui.Type
import com.sahayak.health.core.SymptomCheck
import com.sahayak.health.ui.TestsScreen
import com.sahayak.health.ui.TrackScreen
import com.sahayak.health.ui.Ui
import com.sahayak.health.ui.W
import com.sahayak.health.ui.WorkoutScreen

/**
 * Four tabs, in the order of Arav's design: Home, Checks (phone health checks), Ask (the
 * assistant) and Record (history). The symptom check, emergency page, settings, the
 * workout camera and the walkthrough open over them.
 */
class MainActivity : Activity() {
    private lateinit var chat: ChatScreen
    private lateinit var home: HomeScreen
    private lateinit var track: TrackScreen
    private lateinit var lab: LabScreen
    private lateinit var workout: WorkoutScreen
    private var inWorkout = false
    private lateinit var setup: SetupScreen
    private lateinit var onboarding: Onboarding
    private lateinit var settingsTabs: List<Pair<String, Screen>>
    private val frame by lazy { FrameLayout(this) }
    private val pages by lazy { FrameLayout(this) }
    private val settingsContent by lazy { FrameLayout(this) }
    private lateinit var settingsView: LinearLayout
    private val settingsTabViews = mutableListOf<TextView>()
    private var settingsCurrent = 0
    private var inSettings = false
    private var tab = 0
    private var symptom: SymptomFlow? = null
    private val tabPills = ArrayList<View>()
    private val tabIcons = ArrayList<IconView>()
    private val tabLabels = ArrayList<TextView>()
    private val listener: () -> Unit = {
        chat.refresh()
        if (tab == 0) home.refresh()
        if (inSettings) settingsTabs[settingsCurrent].second.refresh()
    }

    private fun dp(v: Int) = Ui.dp(this, v)
    private val hindi get() = AppPrefs.hindiUi(this)
    private fun t(en: String, hi: String) = if (hindi) hi else en

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashNote.install(this)
        window.statusBarColor = Fx.CANVAS
        window.navigationBarColor = Color.WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) 0x10 else 0)   // SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        ModelFiles.dir(this)
        Background.init(this)
        Background.visible = true

        chat = ChatScreen(this, { openSettings(0) }, { kind, hindi -> showTab(1); lab.hindi = hindi; lab.open(kind) }, { ex, hindi -> openWorkout(ex, hindi) })
        chat.onSos = { openSos() }
        workout = WorkoutScreen(this, { closeWorkout() }, { text, hindi -> if (AppPrefs.speak(this)) chat.voice.speak(text, hindi) },
            { e, hindi -> chat.workoutSaved(e, hindi) })
        lab = LabScreen(this, { showTab(0) }, { busy, line -> chat.labBusy(busy, line) }, { q -> showTab(2); chat.ask(q) })
        home = HomeScreen(this, object : HomeScreen.Actions {
            override fun symptomCheck(area: SymptomCheck.Area?) { openSymptomCheck(area) }
            override fun runCheck(kind: LabIntent.Kind) { openCheck(kind) }
            override fun showTab(index: Int) { this@MainActivity.showTab(index) }
            override fun settings() { openSettings(0) }
            override fun sos() { openSos() }
            override fun speak() { showTab(2); chat.listenNow() }
        })
        track = TrackScreen(this) { kind -> openCheck(kind) }
        setup = SetupScreen(this) { chat.voice.describe }
        settingsTabs = listOf("Setup" to setup, "Speed" to SpeedScreen(this), "Tests" to TestsScreen(this))
        settingsView = buildSettings()
        onboarding = Onboarding(this) { tryHeart ->
            home.rebuild(); track.refresh()
            if (tryHeart) openCheck(LabIntent.Kind.FINGER_PULSE) else showTab(0)
        }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Fx.CANVAS)
        root.addView(pages, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(buildTabBar())
        for (v in listOf(home.view, lab.view, chat.view, track.view)) {
            pages.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            v.visibility = View.GONE
        }
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(settingsView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        settingsView.visibility = View.GONE
        frame.addView(workout.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        workout.view.visibility = View.GONE
        frame.addView(onboarding.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        onboarding.view.visibility = if (AppPrefs.onboarded(this)) View.GONE else View.VISIBLE
        setContentView(frame)
        Type.watch(this)
        showTab(0, animate = false)

        EngineHolder.addListener(listener)
        val model = ModelFiles.preferred(this)
        if (model != null && EngineHolder.engine == null && !EngineHolder.busy) {
            // Load in the background straight away; everything but the assistant works meanwhile.
            EngineHolder.load(this, model, EngineHolder.threads)
        }
        chat.refresh()
    }

    private fun tabNames() = listOf(t("Home", "होम"), t("Checks", "जाँच"), t("Ask", "पूछें"), t("Record", "रिकॉर्ड"))

    private fun buildTabBar(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.addView(View(this).apply { setBackgroundColor(Fx.GLASS_LINE) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(1) / 2 + 1)))
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(Color.WHITE)
        bar.setPadding(dp(8), dp(8), dp(8), dp(12))
        val icons = listOf(Ic.HOME, Ic.PULSE, Ic.CHAT, Ic.CLIPBOARD)
        tabNames().forEachIndexed { i, label ->
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.setGravity(Gravity.CENTER_HORIZONTAL)
            val pill = android.widget.FrameLayout(this)
            val iv = IconView(this, icons[i], Fx.SUB)
            pill.addView(iv, android.widget.FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            cell.addView(pill, LinearLayout.LayoutParams(dp(56), dp(30)))
            val tv = W.text(this, label, 12f, Fx.SUB)
            tv.gravity = Gravity.CENTER
            tv.setPadding(0, dp(4), 0, 0)
            cell.addView(tv)
            cell.contentDescription = label
            cell.setOnClickListener { showTab(i) }
            bar.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            tabIcons += iv; tabLabels += tv; tabPills += pill
        }
        wrap.addView(bar)
        return wrap
    }

    private fun showTab(i: Int, animate: Boolean = true) {
        val old = tab
        tab = i
        val views = listOf(home.view, lab.view, chat.view, track.view)
        views.forEachIndexed { k, v -> if (k != i) v.visibility = View.GONE }
        val v = views[i]
        v.visibility = View.VISIBLE
        if (animate && old != i) {
            v.alpha = 0f
            v.translationX = dp(if (i > old) 18 else -18).toFloat()
            v.animate().alpha(1f).translationX(0f).setInterpolator(Fx.spring(0.6f)).setDuration(320).start()
        }
        tabIcons.forEachIndexed { k, iv -> iv.color = if (k == i) Fx.INDIGO else Fx.SUB }
        tabLabels.forEachIndexed { k, tv ->
            tv.setTextColor(if (k == i) Fx.INDIGO else Fx.SUB)
            tv.typeface = if (k == i) Type.bold(this) else Type.body(this)
        }
        tabPills.forEachIndexed { k, p ->
            p.background = if (k == i) Ui.rounded(Fx.INFO_BG, 15, this) else null
            if (k == i && animate && old != i) { p.scaleX = 0.6f; p.alpha = 0.4f; p.animate().scaleX(1f).alpha(1f).setInterpolator(Fx.spring(1.6f)).setDuration(320).start() }
        }
        when (i) {
            0 -> home.refresh()
            1 -> if (old != 1) lab.open(LabIntent.Kind.MENU)
            2 -> chat.refresh()
            3 -> track.refresh()
        }
    }

    /** The symptom check as full pages over everything (from Home). */
    private fun openSymptomCheck(area: SymptomCheck.Area?) {
        closeSymptom(false)
        val h = hindi
        val f = SymptomFlow(this, h, area, "", null, object : SymptomFlow.Events {
            override fun call(number: String) { com.sahayak.health.app.Skills.dialNumber(this@MainActivity, number) }
            override fun close() { closeSymptom(true) }
            override fun openRecord() { closeSymptom(true); showTab(3) }
            override fun ask(question: String) { closeSymptom(true); showTab(2); chat.ask(question) }
            override fun finished(level: SymptomCheck.Level, title: String, say: String) { if (AppPrefs.speak(this@MainActivity)) chat.voice.speak(say, h) }
        }, page = true)
        showSymptom(f)
    }

    /** SOS: the red emergency page. */
    private fun openSos() {
        closeSymptom(false)
        val f = SymptomFlow(this, hindi, SymptomCheck.Area.OTHER, "", null, object : SymptomFlow.Events {
            override fun call(number: String) { com.sahayak.health.app.Skills.dialNumber(this@MainActivity, number) }
            override fun close() { closeSymptom(true) }
        }, page = true)
        f.sos()
        showSymptom(f)
    }

    private fun showSymptom(f: SymptomFlow) {
        symptom = f
        frame.addView(f.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        f.view.translationY = dp(40).toFloat(); f.view.alpha = 0f
        f.view.animate().translationY(0f).alpha(1f).setInterpolator(Fx.spring(0.6f)).setDuration(340).start()
    }

    private fun closeSymptom(animate: Boolean) {
        val f = symptom ?: return
        symptom = null
        if (!animate) { frame.removeView(f.view); return }
        f.view.animate().translationY(dp(40).toFloat()).alpha(0f).setDuration(200).withEndAction { frame.removeView(f.view) }.start()
        home.refresh(); track.refresh()
    }

    private fun openCheck(kind: LabIntent.Kind) {
        showTab(1)
        lab.hindi = hindi
        lab.open(kind)
    }

    private fun buildSettings(): LinearLayout {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Fx.CANVAS)
        root.isClickable = true

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setGravity(Gravity.CENTER_VERTICAL)
        bar.setPadding(dp(8), dp(10), dp(12), dp(6))
        val back = Icons.box(this, Ic.BACK, Fx.INK, 22, 44)
        back.contentDescription = "Back"
        back.setOnClickListener { closeSettings() }
        bar.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        val title = W.text(this, "Settings", 22f, Fx.NAVY, medium = true)
        title.setPadding(dp(6), 0, 0, 0)
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val lang = W.text(this, if (hindi) "English" else "हिंदी", 14f, Fx.INDIGO, medium = true)
        lang.setPadding(dp(10), dp(8), dp(10), dp(8))
        lang.setOnClickListener {
            AppPrefs.setHindiUi(this, !hindi); lang.text = if (hindi) "English" else "हिंदी"
            home.rebuild(); track.refresh(); lab.hindi = hindi; lab.open(LabIntent.Kind.MENU)
            tabLabels.forEachIndexed { k, tv -> tv.text = tabNames()[k] }
        }
        bar.addView(lang)
        val guide = W.text(this, "Guide", 14f, Fx.INDIGO, medium = true)
        guide.setPadding(dp(10), dp(8), dp(6), dp(8))
        guide.setOnClickListener { closeSettings(); onboarding.restart() }
        bar.addView(guide)
        root.addView(bar)

        val tabRow = LinearLayout(this)
        tabRow.orientation = LinearLayout.HORIZONTAL
        tabRow.setPadding(dp(14), dp(4), dp(14), dp(8))
        settingsTabs.forEachIndexed { i, (label, _) ->
            val tv = TextView(this)
            tv.text = label
            tv.gravity = Gravity.CENTER
            tv.textSize = 15f
            tv.setPadding(0, dp(10), 0, dp(10))
            tv.setOnClickListener { showSettingsTab(i) }
            tabRow.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i < 2) marginEnd = dp(8) })
            settingsTabViews += tv
        }
        root.addView(tabRow)
        root.addView(settingsContent, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun openWorkout(exercise: String, hindi: Boolean) {
        workout.hindi = hindi
        inWorkout = true
        workout.view.visibility = View.VISIBLE
        workout.view.alpha = 0f
        workout.view.scaleX = 0.96f; workout.view.scaleY = 0.96f
        workout.view.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(Ui.decelerate(2f)).setDuration(280).start()
        window.statusBarColor = 0xFF07090C.toInt()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
        workout.open(exercise)
    }

    private fun closeWorkout() {
        if (!inWorkout) return
        inWorkout = false
        workout.stop()
        window.statusBarColor = Fx.CANVAS
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) 0x10 else 0)
        workout.view.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(200)
            .withEndAction { workout.view.visibility = View.GONE }.start()
    }

    private fun openSettings(i: Int) {
        inSettings = true
        showSettingsTab(i)
        settingsView.visibility = View.VISIBLE
        settingsView.translationX = frame.width.toFloat().coerceAtLeast(1f)
        settingsView.animate().translationX(0f).setInterpolator(Fx.spring(0.5f)).setDuration(360).start()
    }

    private fun closeSettings() {
        inSettings = false
        settingsView.animate().translationX(frame.width.toFloat()).setDuration(220)
            .withEndAction { settingsView.visibility = View.GONE }.start()
        chat.refresh(); home.refresh()
    }

    private fun showSettingsTab(i: Int) {
        settingsCurrent = i
        settingsContent.removeAllViews()
        settingsContent.addView(settingsTabs[i].second.view)
        settingsTabViews.forEachIndexed { j, tv ->
            tv.setTextColor(if (j == i) Color.WHITE else Fx.INK)
            tv.background = if (j == i) Ui.rounded(Fx.INDIGO, 20, this) else Ui.rounded(Color.WHITE, 20, this, Fx.GLASS_LINE)
        }
        settingsTabs[i].second.refresh()
    }

    @Deprecated("Plain Activity API, fine for this app")
    override fun onBackPressed() {
        when {
            symptom != null -> symptom?.back()
            onboarding.view.visibility == View.VISIBLE -> { if (!onboarding.back()) super.onBackPressed() }
            inWorkout -> closeWorkout()
            inSettings -> closeSettings()
            tab == 2 && chat.onBack() -> {}
            tab == 1 -> lab.back()
            tab != 0 -> showTab(0)
            else -> super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        Background.visible = true
        chat.onResume()
        chat.refresh()
        if (tab == 0) home.refresh()
        if (tab == 3) track.refresh()
        if (inSettings) settingsTabs[settingsCurrent].second.refresh()
    }

    override fun onPause() {
        Background.visible = false
        chat.onPause()
        lab.onPause()
        if (inWorkout) closeWorkout()
        super.onPause()
    }

    override fun onDestroy() {
        EngineHolder.removeListener(listener)
        lab.stop()
        workout.stop()
        chat.onDestroy()
        super.onDestroy()
    }

    @Deprecated("Plain Activity API, fine for this app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ChatScreen.REQUEST_SYSTEM_VOICE) { if (resultCode == RESULT_OK) chat.onSystemVoiceResult(data); return }
        val uri = data?.data
        if (requestCode == SetupScreen.REQUEST_IMPORT && resultCode == RESULT_OK && uri != null) {
            openSettings(0)
            setup.onPicked(uri)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            ChatScreen.REQUEST_MIC -> chat.onMicPermission(ChatScreen.granted(grantResults))
            LabScreen.REQUEST_CAMERA -> { val g = ChatScreen.granted(grantResults); lab.onCameraPermission(g); chat.onLabCameraPermission(g) }
            WorkoutScreen.REQUEST_CAMERA -> workout.onCameraPermission(ChatScreen.granted(grantResults))
            ChatScreen.REQUEST_STEPS -> chat.onStepsPermission(ChatScreen.granted(grantResults))
        }
    }
}
