package dev.sam.asteroidsparts.features.glyph.gestures

import dev.sam.asteroidsparts.features.glyph.engine.loadPattern
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.PowerManager
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.data.FlipRingerMode
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPlaybackEngine
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect

/** Main-thread event monitor. Its host owns process lifetime and permissions. */
internal class GlyphFlipMonitor(
    context: Context,
    private val withHardware: suspend (suspend (GlyphHardware, Boolean) -> Unit) -> Unit,
) : SensorEventListener {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val sensors = requireNotNull(app.getSystemService(SensorManager::class.java))
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val audio = requireNotNull(app.getSystemService(AudioManager::class.java))
    private val notifications = requireNotNull(app.getSystemService(NotificationManager::class.java))
    // The Phone (3a) accelerometer cannot wake the device. Its facing sensor can.
    private val sensor = sensors.getDefaultSensor(ScreenFacingDetector.SENSOR_TYPE, true)
        ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true)
        ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, false)
    private val detector = FlipDetector()
    private val facing = ScreenFacingDetector()
    private val lease = FlipRingerLease({ audio.ringerMode }, { audio.ringerMode = it })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var active: FlipRuntimeConfig? = null
    private var registered = false
    private var observing = false
    private var playback: Job? = null
    // Non-wakeup accelerometers may stop reporting in suspend. Never leave a ringer lease
    // active on that fallback when the screen goes off.
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (sensor?.isWakeUpSensor != true && intent.action == Intent.ACTION_SCREEN_OFF) resetPosture()
        }
    }

    fun start() {
        if (observing) return
        observing = true
        app.registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
        scope.launch {
            combine(repository.state, controller.policy) { state, policy ->
                val settings = (state as? GlyphSettingsState.Ready)?.settings
                FlipRuntimeConfig.from(settings, policy)
            }.collect { next ->
                if (next == active) return@collect
                resetPosture()
                active = next
                // An on-change sensor repeats its current posture only on registration.
                if (next == null || sensor?.type == ScreenFacingDetector.SENSOR_TYPE) unregister()
                if (next == null) return@collect
                if (!registered) {
                    registered = sensor?.let { sensors.registerListener(this@GlyphFlipMonitor, it, SensorManager.SENSOR_DELAY_NORMAL) } ?: false
                    Log.i(TAG, "Sensor registered=$registered type=${sensor?.type} wakeUp=${sensor?.isWakeUpSensor}")
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val config = active ?: return
        if (sensor?.isWakeUpSensor != true && !power.isInteractive) return
        val edge = when (event.sensor.type) {
            ScreenFacingDetector.SENSOR_TYPE -> event.values.firstOrNull()?.let(facing::sample)
            Sensor.TYPE_ACCELEROMETER -> if (event.values.size < 3) null
                else detector.sample(event.timestamp, event.values[0], event.values[1], event.values[2])
            else -> null
        }
        when (edge) {
            true -> {
                Log.d(TAG, "Face down")
                applyRinger(config.ringer)
                if (config.pattern != null) playback = scope.launch { play(config) }
            }
            false -> { Log.d(TAG, "Face up"); resetOutput() }
            null -> Unit
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun applyRinger(mode: FlipRingerMode) {
        val target = when (mode) {
            FlipRingerMode.FOLLOW_SYSTEM -> return
            FlipRingerMode.RING -> AudioManager.RINGER_MODE_NORMAL
            FlipRingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            FlipRingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
        }
        if (!notifications.isNotificationPolicyAccessGranted) {
            Log.w(TAG, "Ringer change skipped: grant Notification policy access")
            return
        }
        try { lease.enter(target) } catch (error: Exception) { Log.w(TAG, "Ringer change failed", error) }
    }

    private suspend fun play(config: FlipRuntimeConfig) {
        val pattern = config.pattern ?: return
        val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:FlipPulse")
        try {
            wake.acquire(35_000L)
            val source = GlyphPreviewSource.resolve("flip", pattern, config.notificationPattern ?: "Sharp")
            val animation = withContext(Dispatchers.IO) {
                val original = app.loadPattern(source.path)
                if (source.forwardReverse) original.forwardReverse() else original
            }
            val result = controller.tryPlay { level ->
                withHardware { hardware, physical ->
                    check(physical) { "Physical Glyph transport unavailable" }
                    GlyphPlaybackEngine(hardware).play(animation, level)
                }
            }
            Log.d(TAG, "Flip animation: ${result ?: "output busy"}")
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { Log.w(TAG, "Flip playback failed", error) }
        finally { if (wake.isHeld) wake.release() }
    }

    private fun resetOutput() {
        playback?.cancel(); playback = null
        try { lease.release() } catch (error: Exception) { Log.w(TAG, "Ringer restore failed", error) }
    }
    private fun resetPosture() { detector.reset(); facing.reset(); resetOutput() }
    private fun unregister() { if (registered) sensors.unregisterListener(this); registered = false }
    fun close() {
        unregister()
        if (observing) app.unregisterReceiver(screenReceiver)
        observing = false; active = null
        resetPosture(); scope.cancel()
    }
    private companion object { const val TAG = "GlyphFlip" }
}
