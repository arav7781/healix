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
import com.sahayak.health.ui.TestsScreen
import com.sahayak.health.ui.TrackScreen
import com.sahayak.health.ui.Ui
import com.sahayak.health.ui.W
import com.sahayak.health.ui.WorkoutScreen

/**
 * Four tabs: Home (today), Checks (phone health checks), Record (history) and Ask (the
 * assistant, with the symptom check agent). Settings, the workout camera and the
 * walkthrough open over them.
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
        window.statusBarColor = Fx.CANVAS
        window.navigationBarColor = Color.WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) 0x10 else 0)   // SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        ModelFiles.dir(this)
        Background.init(this)
        Background.visible = true

        chat = ChatScreen(this, { openSettings(0) }, { kind, hindi -> showTab(1); lab.hindi = hindi; lab.open(kind) }, { ex, hindi -> openWorkout(ex, hindi) })
        workout = WorkoutScreen(this, { closeWorkout() }, { text, hindi -> if (AppPrefs.speak(this)) chat.voice.speak(text, hindi) },
            { e, hindi -> chat.workoutSaved(e, hindi) })
        lab = LabScreen(this, { showTab(0) }, { busy, line -> chat.labBusy(busy, line) }, { q -> showTab(3); chat.ask(q) })
        home = HomeScreen(this, object : HomeScreen.Actions {
            override fun symptomCheck() { showTab(3); chat.startSymptomCheck() }
            override fun runCheck(kind: LabIntent.Kind) { openCheck(kind) }
            override fun showTab(index: Int) { this@MainActivity.showTab(index) }
            override fun settings() { openSettings(0) }
            override fun sos() { showTab(3); chat.sos() }
            override fun speak() { showTab(3); chat.listenNow() }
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
        for (v in listOf(home.view, lab.view, track.view, chat.view)) {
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
        showTab(0, animate = false)

        EngineHolder.addListener(listener)
        val model = ModelFiles.preferred(this)
        if (model != null && EngineHolder.engine == null && !EngineHolder.busy) {
            // Load in the background straight away; everything but the assistant works meanwhile.
            EngineHolder.load(this, model, EngineHolder.threads)
        }
        chat.refresh()
    }

    private fun buildTabBar(): View {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(Color.WHITE)
        bar.elevation = dp(8).toFloat()
        bar.setPadding(0, dp(6), 0, dp(6))
        val items = listOf(Ic.HOME to t("Home", "होम"), Ic.PULSE to t("Checks", "जाँच"), Ic.CHART to t("Record", "रिकॉर्ड"), Ic.CHAT to t("Ask", "पूछें"))
        items.forEachIndexed { i, (icon, label) ->
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.setGravity(Gravity.CENTER_HORIZONTAL)
            cell.setPadding(0, dp(4), 0, dp(2))
            val iv = IconView(this, icon, 0xFF7A879A.toInt())
            cell.addView(iv, LinearLayout.LayoutParams(dp(24), dp(24)))
            val tv = W.text(this, label, 12f, 0xFF7A879A.toInt(), medium = true)
            tv.gravity = Gravity.CENTER
            tv.setPadding(0, dp(3), 0, 0)
            cell.addView(tv)
            cell.contentDescription = label
            cell.setOnClickListener { showTab(i) }
            bar.addView(cell, LinearLayout.LayoutParams(0, dp(56), 1f))
            tabIcons += iv; tabLabels += tv
        }
        return bar
    }

    private fun showTab(i: Int, animate: Boolean = true) {
        val old = tab
        tab = i
        val views = listOf(home.view, lab.view, track.view, chat.view)
        views.forEachIndexed { k, v -> if (k != i) v.visibility = View.GONE }
        val v = views[i]
        v.visibility = View.VISIBLE
        if (animate && old != i) {
            v.alpha = 0f
            v.translationX = dp(if (i > old) 18 else -18).toFloat()
            v.animate().alpha(1f).translationX(0f).setInterpolator(Fx.spring(0.6f)).setDuration(320).start()
        }
        tabIcons.forEachIndexed { k, iv -> iv.color = if (k == i) Fx.INDIGO else 0xFF7A879A.toInt() }
        tabLabels.forEachIndexed { k, tv -> tv.setTextColor(if (k == i) Fx.INDIGO else 0xFF7A879A.toInt()) }
        when (i) {
            0 -> home.refresh()
            1 -> if (old != 1) lab.open(LabIntent.Kind.MENU)
            2 -> track.refresh()
            3 -> chat.refresh()
        }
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
            tabLabels.forEachIndexed { k, tv -> tv.text = listOf(t("Home", "होम"), t("Checks", "जाँच"), t("Record", "रिकॉर्ड"), t("Ask", "पूछें"))[k] }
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
            onboarding.view.visibility == View.VISIBLE -> super.onBackPressed()
            inWorkout -> closeWorkout()
            inSettings -> closeSettings()
            tab == 3 && chat.onBack() -> {}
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
        if (tab == 2) track.refresh()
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
