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
import com.sahayak.health.ui.LabScreen
import com.sahayak.health.ui.Screen
import com.sahayak.health.ui.SetupScreen
import com.sahayak.health.ui.SpeedScreen
import com.sahayak.health.ui.TestsScreen
import com.sahayak.health.ui.Ui
import com.sahayak.health.ui.WorkoutScreen

/**
 * Two levels: the assistant (orb and conversation) is the home screen; the
 * gear opens Settings, with Setup, Speed and Tests for checking the phone.
 */
class MainActivity : Activity() {
    private lateinit var chat: ChatScreen
    private lateinit var lab: LabScreen
    private var inLab = false
    private lateinit var workout: WorkoutScreen
    private var inWorkout = false
    private lateinit var setup: SetupScreen
    private lateinit var tabs: List<Pair<String, Screen>>
    private val frame by lazy { FrameLayout(this) }
    private val settingsContent by lazy { FrameLayout(this) }
    private lateinit var settingsView: LinearLayout
    private val tabViews = mutableListOf<TextView>()
    private var current = 0
    private var inSettings = false
    private val listener: () -> Unit = {
        chat.refresh()
        if (inSettings) tabs[current].second.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A light, clean look: white bars with dark icons.
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) 0x10 else 0)   // SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        ModelFiles.dir(this)
        Background.init(this)
        Background.visible = true

        chat = ChatScreen(this, { openSettings(0) }, { kind, hindi -> openLab(kind, hindi) }, { ex, hindi -> openWorkout(ex, hindi) })
        workout = WorkoutScreen(this, { closeWorkout() }, { text, hindi -> if (AppPrefs.speak(this)) chat.voice.speak(text, hindi) },
            { e, hindi -> chat.workoutSaved(e, hindi) })
        lab = LabScreen(this, { closeLab() }, { busy, line -> chat.labBusy(busy, line) }, { q -> chat.ask(q) })
        setup = SetupScreen(this) { chat.voice.describe }
        tabs = listOf("Setup" to setup, "Speed" to SpeedScreen(this), "Tests" to TestsScreen(this))
        settingsView = buildSettings()

        frame.addView(chat.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(settingsView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        settingsView.visibility = View.GONE
        frame.addView(lab.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        lab.view.visibility = View.GONE
        frame.addView(workout.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        workout.view.visibility = View.GONE
        setContentView(frame)

        EngineHolder.addListener(listener)
        val model = ModelFiles.preferred(this)
        if (model == null && EngineHolder.engine == null) {
            openSettings(0)
        } else if (model != null && EngineHolder.engine == null && !EngineHolder.busy) {
            // Load in the background straight away; the orb shows the progress.
            EngineHolder.load(this, model, EngineHolder.threads)
        }
        chat.refresh()
    }

    private fun buildSettings(): LinearLayout {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.WHITE)
        root.isClickable = true

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setGravity(Gravity.CENTER_VERTICAL)
        bar.setBackgroundColor(0xFF16181A.toInt())
        bar.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 26f
        back.setTextColor(Color.WHITE)
        back.gravity = Gravity.CENTER
        back.contentDescription = "Back to the assistant"
        back.setOnClickListener { closeSettings() }
        bar.addView(back, LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)))
        val title = TextView(this)
        title.text = "Settings and tests"
        title.textSize = 20f
        title.setTextColor(Color.WHITE)
        bar.addView(title)
        root.addView(bar)

        val tabRow = LinearLayout(this)
        tabRow.orientation = LinearLayout.HORIZONTAL
        tabRow.setBackgroundColor(Ui.CARD)
        tabs.forEachIndexed { i, (label, _) ->
            val t = TextView(this)
            t.text = label
            t.gravity = Gravity.CENTER
            t.textSize = 16f
            t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12))
            t.setOnClickListener { showTab(i) }
            tabRow.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            tabViews += t
        }
        root.addView(tabRow)
        root.addView(settingsContent, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun openLab(kind: LabIntent.Kind, hindi: Boolean) {
        lab.hindi = hindi
        lab.open(kind)
        if (inLab) return
        inLab = true
        lab.view.visibility = View.VISIBLE
        lab.view.translationY = frame.height.toFloat().coerceAtLeast(1f)
        lab.view.animate().translationY(0f).setInterpolator(Ui.decelerate(2f)).setDuration(300).start()
    }

    private fun openWorkout(exercise: String, hindi: Boolean) {
        if (inLab) closeLab()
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
        window.statusBarColor = Color.WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) 0x10 else 0)
        workout.view.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(200)
            .withEndAction { workout.view.visibility = View.GONE }.start()
    }

    private fun closeLab() {
        if (!inLab) return
        inLab = false
        lab.stop()
        lab.view.animate().translationY(frame.height.toFloat()).setDuration(240)
            .withEndAction { lab.view.visibility = View.GONE }.start()
    }

    private fun openSettings(tab: Int) {
        inSettings = true
        showTab(tab)
        settingsView.visibility = View.VISIBLE
        settingsView.translationX = frame.width.toFloat().coerceAtLeast(1f)
        settingsView.animate().translationX(0f).setInterpolator(Ui.decelerate(2f)).setDuration(260).start()
    }

    private fun closeSettings() {
        inSettings = false
        settingsView.animate().translationX(frame.width.toFloat()).setDuration(220)
            .withEndAction { settingsView.visibility = View.GONE }.start()
        chat.refresh()
    }

    private fun showTab(i: Int) {
        current = i
        settingsContent.removeAllViews()
        settingsContent.addView(tabs[i].second.view)
        tabViews.forEachIndexed { j, t ->
            t.setTextColor(if (j == i) Ui.ACCENT else Ui.MUTED)
            t.setBackgroundColor(if (j == i) Ui.ACCENT_LIGHT else Ui.CARD)
        }
        tabs[i].second.refresh()
    }

    @Deprecated("Plain Activity API, fine for this app")
    override fun onBackPressed() {
        when {
            inWorkout -> closeWorkout()
            chat.onBack() -> {}
            inLab -> lab.back()
            inSettings -> closeSettings()
            else -> super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        Background.visible = true
        chat.onResume()
        chat.refresh()
        if (inSettings) tabs[current].second.refresh()
    }

    override fun onPause() {
        Background.visible = false
        chat.onPause()
        if (inLab) lab.onPause()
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
            ChatScreen.REQUEST_CONTACTS -> chat.onContactsPermission(ChatScreen.granted(grantResults))
            ChatScreen.REQUEST_MIC -> chat.onMicPermission(ChatScreen.granted(grantResults))
            LabScreen.REQUEST_CAMERA -> { val g = ChatScreen.granted(grantResults); lab.onCameraPermission(g); chat.onLabCameraPermission(g) }
            WorkoutScreen.REQUEST_CAMERA -> workout.onCameraPermission(ChatScreen.granted(grantResults))
            ChatScreen.REQUEST_STEPS -> chat.onStepsPermission(ChatScreen.granted(grantResults))
        }
    }
}
