package com.sahayak.health.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Size
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.sahayak.health.app.FitnessStore
import com.sahayak.health.app.MotionCamera
import com.sahayak.health.core.Exercises
import com.sahayak.health.core.Lang
import com.sahayak.health.core.RepCounter
import com.sahayak.health.core.WorkoutEntry

/**
 * Live workout: the front camera watches you exercise and counts reps on the phone,
 * speaking each count. No pose model and no pictures saved: only the movement of
 * light, row by row, is used. Prop the phone up so your whole body is in view.
 */
class WorkoutScreen(
    private val activity: Activity,
    private val close: () -> Unit,
    private val speak: (String, Boolean) -> Unit,
    private val onSaved: (WorkoutEntry, Boolean) -> Unit,
) {
    private val root = FrameLayout(activity)
    val view: View = root
    var hindi = false
    private var exercise = "squats"
    private val counter = RepCounter()
    private var camera: MotionCamera? = null
    private var preview: TextureView? = null
    private val count = TextView(activity)
    private val status = TextView(activity)
    private val meter = LevelMeter(activity)
    private val chipRow = LinearLayout(activity)
    private var startedAt = 0L
    private var lastSpoken = 0
    private var pendingPermission = false
    private val previewBox = FrameLayout(activity)

    private fun dp(v: Int) = Ui.dp(activity, v)
    private fun t(en: String, hi: String) = Lang.t(hindi, en, hi)

    init {
        root.setBackgroundColor(0xFF07090C.toInt())
        root.isClickable = true
    }

    fun open(ex: String) {
        exercise = Exercises.find(ex) ?: ex.ifBlank { "squats" }
        build()
        start()
    }

    private fun build() {
        root.removeAllViews()
        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Top: close, title, and the "camera only on this phone" note.
        val top = LinearLayout(activity)
        top.orientation = LinearLayout.HORIZONTAL
        top.setGravity(Gravity.CENTER_VERTICAL)
        top.setPadding(dp(8), dp(10), dp(16), dp(6))
        val x = TextView(activity)
        x.text = "✕"
        x.textSize = 20f
        x.setTextColor(Color.WHITE)
        x.gravity = Gravity.CENTER
        x.background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(0x22FFFFFF) }
        x.contentDescription = t("Close", "बंद करें")
        x.setOnClickListener { stop(); close() }
        top.addView(x, LinearLayout.LayoutParams(dp(44), dp(44)))
        val title = TextView(activity)
        title.text = t("Live workout", "लाइव कसरत")
        title.textSize = 19f
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        title.setPadding(dp(12), 0, 0, 0)
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val lock = TextView(activity)
        lock.text = t("🔒 on-device", "🔒 फ़ोन पर ही")
        lock.textSize = 12f
        lock.setTextColor(0xAAFFFFFF.toInt())
        top.addView(lock)
        col.addView(top)

        // The camera, with the count over it.
        previewBox.removeAllViews()
        previewBox.background = Ui.rounded(0xFF11151B.toInt(), 28, activity)
        previewBox.clipToOutline = true
        val tv = TextureView(activity)
        tv.scaleX = -1f   // a mirror, like a front camera app
        previewBox.addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        preview = tv
        val shade = View(activity)
        shade.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0x00000000, 0xAA000000.toInt()))
        previewBox.addView(shade, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        count.text = "0"
        count.textSize = 96f
        count.setTextColor(Color.WHITE)
        count.typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
        count.setShadowLayer(dp(8).toFloat(), 0f, 0f, 0x88000000.toInt())
        previewBox.addView(count, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(22), 0, 0, dp(40)) })
        status.textSize = 15f
        status.setTextColor(0xDDFFFFFF.toInt())
        previewBox.addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(26), 0, dp(60), dp(18)) })
        previewBox.addView(meter, FrameLayout.LayoutParams(dp(10), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END)
            .apply { setMargins(0, dp(24), dp(18), dp(24)) })
        col.addView(previewBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(dp(12), dp(4), dp(12), dp(10)) })

        // Exercise chips.
        val hs = HorizontalScrollView(activity)
        hs.isHorizontalScrollBarEnabled = false
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.setPadding(dp(12), 0, dp(12), 0)
        hs.addView(chipRow)
        col.addView(hs)
        paintChips()

        // Buttons.
        val buttons = LinearLayout(activity)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.setPadding(dp(12), dp(12), dp(12), dp(16))
        val reset = pill(t("Reset", "फिर से"), primary = false) { resetCount() }
        buttons.addView(reset, LinearLayout.LayoutParams(0, dp(54), 1f).apply { marginEnd = dp(10) })
        val save = pill(t("Finish & save", "पूरा करें और सेव"), primary = true) { finish() }
        buttons.addView(save, LinearLayout.LayoutParams(0, dp(54), 2f))
        col.addView(buttons)
        status.text = t("Prop the phone up and step back so your whole body is in view.",
            "फ़ोन टिकाकर रखें और इतना पीछे हटें कि पूरा शरीर दिखे।")
    }

    private fun paintChips() {
        chipRow.removeAllViews()
        for (ex in Exercises.cameraFriendly) {
            val c = TextView(activity)
            c.text = Exercises.label(ex, hindi)
            c.textSize = 15f
            c.gravity = Gravity.CENTER
            c.setPadding(dp(16), 0, dp(16), 0)
            val on = ex == exercise
            c.setTextColor(if (on) Color.BLACK else Color.WHITE)
            c.background = Ui.rounded(if (on) Color.WHITE else 0x22FFFFFF, 20, activity)
            c.setOnClickListener {
                exercise = ex
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                paintChips(); resetCount()
            }
            chipRow.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply { marginEnd = dp(8) })
        }
    }

    private fun pill(label: String, primary: Boolean, onClick: () -> Unit): TextView {
        val b = TextView(activity)
        b.text = label
        b.textSize = 17f
        b.gravity = Gravity.CENTER
        b.setTextColor(if (primary) Color.BLACK else Color.WHITE)
        b.background = Ui.rounded(if (primary) Color.WHITE else 0x22FFFFFF, 27, activity)
        b.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        return b
    }

    private fun start() {
        if (activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingPermission = true
            activity.requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
            return
        }
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        resetCount()
        val tv = preview ?: return
        val go = { st: SurfaceTexture ->
            camera?.stop()
            val cam = MotionCamera(activity, front = true, preview = st, listener = object : MotionCamera.Listener {
                override fun onGrid(grey: IntArray, w: Int, h: Int, tMillis: Long, verticalIsX: Boolean) = onFrame(grey, w, h, tMillis, verticalIsX)
                override fun onCameraError(message: String) { status.text = message }
                override fun onCameraStarted(previewSize: Size?, sensorDegrees: Int) {
                    speak(t("Ready. Start your ${Exercises.label(exercise, false)}.", "तैयार। ${Exercises.label(exercise, true)} शुरू कीजिए।"), hindi)
                }
            })
            camera = cam
            cam.start()
        }
        if (tv.isAvailable) go(tv.surfaceTexture) else tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { go(st) }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { camera?.stop(); return true }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    fun onCameraPermission(granted: Boolean) {
        if (!pendingPermission) return
        pendingPermission = false
        if (granted) start() else status.text = t("The rep counter needs the camera. Nothing is recorded or sent.",
            "रेप गिनने के लिए कैमरा चाहिए। कुछ रिकॉर्ड या भेजा नहीं जाता।")
    }

    private fun resetCount() {
        counter.reset()
        lastSpoken = 0
        startedAt = System.currentTimeMillis()
        count.text = "0"
    }

    private fun onFrame(grey: IntArray, w: Int, h: Int, tMillis: Long, verticalIsX: Boolean) {
        val reps = counter.feed(grey, w, h, tMillis, verticalIsX)
        meter.level = counter.level.toFloat()
        meter.active = counter.coverage > 0.08
        meter.invalidate()
        if (reps != lastSpoken) {
            lastSpoken = reps
            count.text = reps.toString()
            count.animate().cancel()
            count.scaleX = 1.18f; count.scaleY = 1.18f
            count.animate().scaleX(1f).scaleY(1f).setInterpolator(Ui.overshoot(2f)).setDuration(260).start()
            root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            speak(reps.toString(), hindi)
            status.text = Exercises.label(exercise, hindi)
        } else if (counter.coverage < 0.05 && reps == 0) {
            status.text = t("I can't see movement yet. Step back so your whole body is in view.",
                "अभी हलचल नहीं दिख रही। थोड़ा पीछे हटें ताकि पूरा शरीर दिखे।")
        }
    }

    private fun finish() {
        val reps = counter.reps
        stop()
        if (reps > 0) {
            val mins = (System.currentTimeMillis() - startedAt) / 60000.0
            val e = WorkoutEntry(exercise, reps, 1, Math.round(mins * 10) / 10.0, 0.0, 0.0, System.currentTimeMillis(), "camera")
            FitnessStore.add(activity, e)
            onSaved(e, hindi)
        }
        close()
    }

    fun stop() {
        camera?.stop()
        camera = null
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** A thin vertical bar showing where the body is in its movement. */
    private class LevelMeter(context: Context) : View(context) {
        var level = 0.5f
        var active = false
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            r.set(0f, 0f, w, h)
            canvas.drawRoundRect(r, w / 2, w / 2, track)
            dot.color = if (active) 0xFF5EE6A8.toInt() else 0x88FFFFFF.toInt()
            val y = (1f - level) * (h - w) + w / 2
            canvas.drawCircle(w / 2, y, w / 2 + 2, dot)
        }
    }

    companion object {
        const val REQUEST_CAMERA = 47
    }
}
