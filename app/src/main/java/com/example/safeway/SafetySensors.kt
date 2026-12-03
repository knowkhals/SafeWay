package com.example.safeway

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

class SafetySensors(
    context: Context,
    private val onLight: (Float) -> Unit,
    private val onImpact: (Float) -> Unit
) : SensorEventListener {

    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val light: Sensor? = sm.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var lastImpact = 0L
    private var lastLight = 0L

    fun start() {
        light?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        accel?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val now = System.currentTimeMillis()
        when (e.sensor.type) {
            Sensor.TYPE_LIGHT -> {
                if (now - lastLight > 1000) { // perbarui maksimal sekali per detik
                    lastLight = now
                    onLight(e.values[0])
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val x = e.values[0]
                val y = e.values[1]
                val z = e.values[2]
                val total = sqrt(x * x + y * y + z * z) // diam = sekitar 9,8
                if (total > IMPACT_THRESHOLD && now - lastImpact > 30000) {
                    lastImpact = now
                    onImpact(total)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    companion object {
        // Batas guncangan (m/s²). Naikkan kalau terlalu sensitif, turunkan kalau susah terpicu.
        const val IMPACT_THRESHOLD = 28f
    }
}