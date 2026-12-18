package com.sahayak.health.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/** The phone's accelerometer, about 50 readings a second, delivered on the main thread. */
class Motion(context: Context, private val onReading: (t: Double, x: Double, y: Double, z: Double) -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var t0 = -1L

    val available: Boolean get() = sensor != null

    fun start(): Boolean {
        val s = sensor ?: return false
        t0 = -1L
        return sm.registerListener(this, s, 20_000)
    }

    fun stop() { sm.unregisterListener(this) }

    override fun onSensorChanged(e: SensorEvent) {
        if (t0 < 0) t0 = e.timestamp
        onReading((e.timestamp - t0) / 1e9, e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
