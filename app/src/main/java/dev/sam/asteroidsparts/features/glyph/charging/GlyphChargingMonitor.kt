package dev.sam.asteroidsparts.features.glyph.charging

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPlaybackEngine
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Event-driven charging feature, independent of its UI and service host.
 * Start/close on main. A host must keep the process alive and declare WAKE_LOCK.
 */
internal class GlyphChargingMonitor(
    context: Context,
    private val withHardware: suspend (suspend (GlyphHardware, Boolean) -> Unit) -> Unit,
) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val tracker = ChargingConnectionTracker()
    private var registered = false
    private var playback: Job? = null
    private var plugged = false
    private var level: Float? = null
    private var shakeAllowed = false
    private val shake = ChargingShakeSensor(app, ::onShake)
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { readBattery(intent) }
    }

    fun start() {
        if (registered) return
        val sticky = app.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            Context.RECEIVER_NOT_EXPORTED)
        registered = true
        sticky?.let(::readBattery)
        scope.launch {
            combine(repository.state, controller.policy) { state, policy ->
                val settings = (state as? GlyphSettingsState.Ready)?.settings
                settings != null && settings.enabled && settings.chargingEnabled &&
                    settings.chargingShakeEnabled && policy is GlyphRuntimePolicy.Allowed
            }.distinctUntilChanged().collect { shakeAllowed = it; updateShake() }
        }
    }

    private fun updateShake() = shake.setRunning(registered && plugged && shakeAllowed)

    private fun onShake() {
        Log.d(TAG, "Shake")
        val fraction = level ?: return
        if (playback?.isActive == true) return
        playback = scope.launch { play(fraction) }
    }

    private fun readBattery(intent: Intent) {
        if (intent.action != Intent.ACTION_BATTERY_CHANGED || !intent.hasExtra(BatteryManager.EXTRA_PLUGGED)) return
        val source = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        if (source < 0) return
        val charge = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        plugged = source != 0
        level = batteryFraction(charge, scale)
        updateShake()
        when (val event = tracker.update(plugged, charge, scale)) {
            null -> Unit
            ChargingEvent.Disconnected -> { playback?.cancel(); playback = null }
            is ChargingEvent.Connected -> {
                playback?.cancel()
                event.fraction?.let { fraction -> playback = scope.launch { play(fraction) } }
            }
        }
    }

    private suspend fun play(fraction: Float) {
        if (controller.policy.value == GlyphRuntimePolicy.Blocked.SCHEDULE) return
        // Keep CPU awake only for this bounded event (not while monitoring).
        val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:ChargingPulse")
        try {
            wake.acquire(8_000L)
            val config = withTimeoutOrNull(1_000L) {
                (repository.state.first { it !is GlyphSettingsState.Loading } as? GlyphSettingsState.Ready)?.settings
            } ?: return
            if (!config.enabled || !config.chargingEnabled) return
            val animation = chargingPattern(config.chargingStrip, config.chargingDirection, fraction)
            coroutineScope {
                // Also cancel if the charging-specific preference changes during a pulse.
                val task = launch {
                    val result = controller.tryPlay { level ->
                        withHardware { hardware, physical ->
                            check(physical) { "Physical Glyph transport unavailable" }
                            GlyphPlaybackEngine(hardware).play(animation, level)
                        }
                    }
                    val finalFrame = animation[animation.frameCount - 1]
                    val finalChannels = finalFrame.copyChannels()
                    val lit = config.chargingStrip.channels.count { finalChannels[it] > 0 }
                    Log.d(TAG, "Charging battery=${(fraction * 100).roundToInt()}%, " +
                        "strip=${config.chargingStrip.name}, LEDs=$lit/${config.chargingStrip.channels.count()}: " +
                        "${result ?: "output busy"}")
                }
                val watcher = launch {
                    repository.state.first { state ->
                        val next = (state as? GlyphSettingsState.Ready)?.settings
                        next == null || !next.chargingEnabled || next.chargingStrip != config.chargingStrip ||
                            next.chargingDirection != config.chargingDirection
                    }
                    task.cancel()
                }
                try { task.join() } finally { watcher.cancel() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Charging playback failed", error)
        } finally {
            if (wake.isHeld) wake.release()
        }
    }

    fun close() {
        if (registered) { app.unregisterReceiver(receiver); registered = false }
        updateShake()
        scope.cancel()
    }

    private companion object { const val TAG = "GlyphCharging" }
}
