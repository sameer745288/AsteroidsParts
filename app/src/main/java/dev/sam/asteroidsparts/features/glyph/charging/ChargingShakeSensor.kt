package dev.sam.asteroidsparts.features.glyph.charging

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.util.Log

/** Main-thread shake source. The caller runs it only while external power is connected. */
internal class ChargingShakeSensor(context: Context, private val onShake: () -> Unit) : SensorEventListener {
    private val sensors = requireNotNull(context.getSystemService(SensorManager::class.java))
    private val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    // The accelerometer cannot wake the Phone (3a), so suspend would hide a shake with the
    // screen off. Staying awake is limited to external power and released on disconnect.
    private val wake = requireNotNull(context.getSystemService(PowerManager::class.java))
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:ChargingShake")
        .apply { setReferenceCounted(false) }
    private val detector = ShakeDetector()
    private var running = false

    fun setRunning(wanted: Boolean) {
        if (wanted == running) return
        if (wanted) {
            val source = sensor ?: return
            detector.reset()
            if (!sensors.registerListener(this, source, SensorManager.SENSOR_DELAY_GAME)) return
            running = true
            wake.acquire()
        } else {
            running = false
            sensors.unregisterListener(this)
            if (wake.isHeld) wake.release()
        }
        Log.i("GlyphCharging", "Shake sensor running=$running")
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!running || event.values.size < 3) return
        if (detector.sample(event.timestamp, event.values[0], event.values[1], event.values[2])) onShake()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
