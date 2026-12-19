package com.sahayak.health.app

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.sahayak.health.core.ActivityQuestion
import com.sahayak.health.core.FitnessSummary
import com.sahayak.health.core.WorkoutEntry
import java.io.File
import java.util.TimeZone

/**
 * Workouts the person logs (by chat or the camera counter), one JSON line each in
 * the app's private files, and today's steps from the phone's own step sensor.
 * Nothing leaves the phone.
 */
object FitnessStore {
    private fun file(context: Context): File = File(context.filesDir, "fitness/workouts.jsonl").also { it.parentFile?.mkdirs() }

    fun add(context: Context, e: WorkoutEntry) {
        synchronized(this) { file(context).appendText(e.toJson() + "\n") }
    }

    fun all(context: Context): List<WorkoutEntry> = synchronized(this) {
        val f = file(context)
        if (!f.exists()) emptyList() else f.readLines().mapNotNull { WorkoutEntry.fromJson(it) }
    }

    /** Removes the newest entry (for "undo"). */
    fun removeLast(context: Context): WorkoutEntry? = synchronized(this) {
        val f = file(context)
        if (!f.exists()) return null
        val lines = f.readLines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return null
        f.writeText(lines.dropLast(1).joinToString("") { it + "\n" })
        WorkoutEntry.fromJson(lines.last())
    }

    fun summary(context: Context, period: ActivityQuestion.Period, hindi: Boolean): String {
        val now = System.currentTimeMillis()
        return FitnessSummary.summarize(all(context), period, now, TimeZone.getDefault().getOffset(now).toLong(), steps(context), hindi)
    }

    // --- steps -------------------------------------------------------------------

    private var latestCounter = -1f
    private var listening = false

    fun stepPermission(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 29 ||
            context.checkSelfPermission("android.permission.ACTIVITY_RECOGNITION") == PackageManager.PERMISSION_GRANTED

    /** Starts listening to the step counter (cheap: it's a hardware counter). */
    fun startSteps(context: Context) {
        if (listening || !stepPermission(context)) return
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        val app = context.applicationContext
        listening = sm.registerListener(object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                latestCounter = event.values[0]
                remember(app)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    private fun remember(context: Context) {
        val p = context.getSharedPreferences("healix_steps", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val day = FitnessSummary.dayStart(now, TimeZone.getDefault().getOffset(now).toLong())
        val savedDay = p.getLong("day", 0L)
        val base = p.getFloat("base", -1f)
        // A new day, a first reading, or a phone restart (the counter starts again from 0).
        if (savedDay != day || base < 0 || latestCounter < base) {
            p.edit().putLong("day", day).putFloat("base", latestCounter).apply()
        }
        // Keep a running total for each day, for the week chart.
        val b2 = p.getFloat("base", latestCounter)
        val today = (latestCounter - b2).toInt().coerceAtLeast(0)
        val key = "d_$day"
        if (today - p.getInt(key, 0) >= 10 || today < p.getInt(key, 0)) p.edit().putInt(key, maxOf(today, p.getInt(key, 0))).apply()
    }

    /** Steps for the last 7 days, oldest first (today last); null where nothing was counted. */
    fun week(context: Context): List<Int?> {
        val p = context.getSharedPreferences("healix_steps", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val today = FitnessSummary.dayStart(now, TimeZone.getDefault().getOffset(now).toLong())
        return (6 downTo 0).map { k ->
            val d = today - k * 86_400_000L
            if (k == 0) steps(context) ?: (if (p.contains("d_$d")) p.getInt("d_$d", 0) else null)
            else if (p.contains("d_$d")) p.getInt("d_$d", 0) else null
        }
    }

    /** Steps today since Healix first saw the counter today, or null if there's no counter or permission. */
    fun steps(context: Context): Int? {
        if (!stepPermission(context) || latestCounter < 0) return null
        val p = context.getSharedPreferences("healix_steps", Context.MODE_PRIVATE)
        val base = p.getFloat("base", -1f)
        if (base < 0) return null
        return (latestCounter - base).toInt().coerceAtLeast(0)
    }

    const val STEP_PERMISSION = "android.permission.ACTIVITY_RECOGNITION"
}
