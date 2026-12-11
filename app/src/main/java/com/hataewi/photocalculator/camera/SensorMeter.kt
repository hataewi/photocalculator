package com.hataewi.photocalculator.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Incident-light meter backed by the ambient light sensor. Readings are passed
 * through a short median window because phone light sensors are noisy.
 */
class SensorMeter(context: Context) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val window = ArrayDeque<Float>()

    var onLux: ((Float) -> Unit)? = null

    val available: Boolean get() = sensor != null

    fun start() {
        val light = sensor ?: return
        sensorManager.registerListener(this, light, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        window.clear()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val lux = event.values.firstOrNull() ?: return
        // Some devices (and the emulator) report 0 lx when the sensor is not
        // covered by data yet; feeding that into the meter would produce a -11 EV scene.
        if (lux < MIN_LUX) return
        window.addLast(lux)
        while (window.size > 5) window.removeFirst()
        val sorted = window.sorted()
        onLux?.invoke(sorted[sorted.size / 2])
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val MIN_LUX = 0.5f
    }
}
