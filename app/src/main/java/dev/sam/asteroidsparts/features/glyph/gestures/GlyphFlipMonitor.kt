package dev.sam.asteroidsparts.features.glyph.gestures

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
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.FlipRingerMode
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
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
    private val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true)
        ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, false)
    private val detector = FlipDetector()
    private val lease = FlipRingerLease({ audio.ringerMode }, { audio.ringerMode = it })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private data class Config(val animate: Boolean, val pattern: String, val notificationPattern: String, val ringer: FlipRingerMode)
    private var active: Config? = null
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
                if (settings == null || !settings.enabled || !settings.flipToGlyphEnabled || policy !is GlyphRuntimePolicy.Allowed) null
                else Config(settings.flipAnimationEnabled, settings.flipPattern, settings.notificationPattern, settings.flipRingerMode)
            }.collect { next ->
                if (next == active) return@collect
                resetPosture()
                active = next
                if (next == null) unregister()
                else if (!registered) {
                    registered = sensor?.let { sensors.registerListener(this@GlyphFlipMonitor, it, SensorManager.SENSOR_DELAY_NORMAL) } ?: false
                    Log.i(TAG, "Accelerometer registered=$registered wakeUp=${sensor?.isWakeUpSensor}")
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val config = active ?: return
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER || event.values.size < 3) return
        if (sensor?.isWakeUpSensor != true && !power.isInteractive) return
        when (detector.sample(event.timestamp, event.values[0], event.values[1], event.values[2])) {
            true -> {
                Log.d(TAG, "Face down")
                applyRinger(config.ringer)
                if (config.animate) playback = scope.launch { play(config) }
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

    private suspend fun play(config: Config) {
        val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:FlipPulse")
        try {
            wake.acquire(35_000L)
            val source = GlyphPreviewSource.resolve("flip", config.pattern, config.notificationPattern)
            val animation = withContext(Dispatchers.IO) {
                val original = app.assets.open(source.path).reader().use { GlyphAnimation.parseCsv(it) }
                val count = original.frameCount * if (source.forwardReverse) 2 else 1
                require(count <= 30 * GlyphAnimation.FPS)
                if (source.forwardReverse) GlyphAnimation(List(count) { i -> original[if (i < original.frameCount) i else count - 1 - i] }) else original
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
    private fun resetPosture() { detector.reset(); resetOutput() }
    private fun unregister() { if (registered) sensors.unregisterListener(this); registered = false }
    fun close() {
        unregister()
        if (observing) app.unregisterReceiver(screenReceiver)
        observing = false; active = null
        resetPosture(); scope.cancel()
    }
    private companion object { const val TAG = "GlyphFlip" }
}
