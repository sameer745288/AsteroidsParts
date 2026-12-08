package dev.sam.asteroidsparts.features.glyph.calls

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackResult
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPlaybackEngine
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Main-process event monitor. Transport and notification listener lifecycle are supplied by the host. */
internal class GlyphVoipMonitor(context: Context,
    private val withHardware: suspend (suspend (GlyphHardware, Boolean) -> Unit) -> Unit) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val events = MutableStateFlow(VoipCallState())
    private var connected = false

    init {
        scope.launch {
            combine(events, repository.state, controller.policy, controller.cellularRinging) { event, state, policy, cellular ->
                VoipPlaybackConfig.resolve(event, (state as? GlyphSettingsState.Ready)?.settings, policy, cellular,
                    SystemClock.elapsedRealtime())
            }.distinctUntilChanged().collectLatest { config ->
                if (config != null) {
                    val remaining = VoipPlaybackConfig.MAX_RING_MS - (SystemClock.elapsedRealtime() - config.event.firstSeenMs)
                    if (remaining > 0) withTimeoutOrNull(remaining) {
                        controller.withCallPriority { play(config) }
                    }
                }
            }
        }
    }

    fun connect() {
        connected = true
        events.value = VoipCallState() // Never replay notifications already present at connection.
        Log.i(TAG, "Third-party call listener connected")
    }

    fun post(key: String, pkg: String, callType: Int?, categoryCall: Boolean, fullScreen: Boolean, groupSummary: Boolean) {
        if (!connected || pkg == app.packageName) return
        val selected = (repository.state.value as? GlyphSettingsState.Ready)?.settings?.appCalls?.get(pkg)?.enabled == true
        if (!selected) { events.value = events.value.remove(key); return }
        val incoming = VoipCallSignal.incoming(callType, categoryCall, fullScreen, groupSummary)
        Log.d(TAG, "Call signal: app=$pkg type=$callType categoryCall=$categoryCall fullScreen=$fullScreen incoming=$incoming")
        events.value = events.value.post(key, pkg, incoming, SystemClock.elapsedRealtime())
    }

    fun remove(key: String) { events.value = events.value.remove(key) }
    fun disconnect() { connected = false; events.value = VoipCallState(); Log.i(TAG, "Third-party call listener disconnected") }
    fun close() { disconnect(); scope.cancel() }

    private suspend fun play(config: VoipPlaybackConfig) {
        try {
            val animation = withContext(Dispatchers.IO) {
                val path = GlyphPreviewSource.resolve("call", config.pattern).path
                app.assets.open(path).reader().use { GlyphAnimation.parseCsv(it) }
            }
            Log.d(TAG, "Playing app call animation: app=${config.event.packageName}, pattern=${config.pattern}, reverse=${config.reverse}")
            while (currentCoroutineContext().isActive) {
                val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:VoipPulse")
                val result = try {
                    wake.acquire(65_000L)
                    controller.playCall { level ->
                        withHardware { hardware, physical ->
                            check(physical) { "Physical Glyph transport unavailable" }
                            GlyphPlaybackEngine(hardware).play(animation, level, reverse = config.reverse)
                        }
                    }
                } finally { if (wake.isHeld) wake.release() }
                if (result != GlyphPlaybackResult.Completed) return
                delay(100)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Log.w(TAG, "App call playback failed: ${e.javaClass.simpleName}") }
        finally { Log.d(TAG, "App call playback released") }
    }

    private companion object { const val TAG = "GlyphVoip" }
}
