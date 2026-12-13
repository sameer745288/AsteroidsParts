package dev.sam.asteroidsparts.features.glyph.controller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStreamMetrics
import java.io.IOException
import dev.sam.asteroidsparts.features.glyph.engine.holdGlyphFrames
import dev.sam.asteroidsparts.features.glyph.engine.withGlyphPreviewHardware
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Shared by every Glyph Activity and future event controllers, in the application process. */
internal class GlyphController private constructor(context: Context) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settings = GlyphSettingsRepository.get(app)
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val powerSave = MutableStateFlow(power.isPowerSaveMode)
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                powerSave.value = power.isPowerSaveMode
            }
        }
    }

    init {
        // Process-lifetime receiver. The system is authoritative; no broadcast extras are trusted.
        app.registerReceiver(powerReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            Context.RECEIVER_NOT_EXPORTED)
        powerSave.value = power.isPowerSaveMode
    }

    val policy: StateFlow<GlyphRuntimePolicy> = combine(settings.state, powerSave) { state, saving ->
        GlyphRuntimePolicy.evaluate((state as? GlyphSettingsState.Ready)?.settings, saving)
    }.stateIn(scope, SharingStarted.Eagerly,
        GlyphRuntimePolicy.evaluate((settings.state.value as? GlyphSettingsState.Ready)?.settings, powerSave.value))

    private val cellularState = MutableStateFlow(false)
    val cellularRinging: StateFlow<Boolean> = cellularState
    fun setCellularRinging(ringing: Boolean) { cellularState.value = ringing }

    val musicOutputMetrics = GlyphStreamMetrics()
    val volumeOutputMetrics = GlyphStreamMetrics()

    private val coordinator = GlyphPlaybackCoordinator(policy, nowMillis = SystemClock::elapsedRealtime)

    init { musicOutputMetrics.closeReason = { coordinator.musicCloseReason(musicOutputMetrics.brightness.get()) } }

    init {
        scope.launch {
            coordinator.maintainPersistentOutput(onFailure = { error ->
                Log.w("GlyphController", "Persistent output failed", error)
            }) { frames ->
                val source = frames.first().source
                val volume = source == GlyphPersistentSource.VOLUME_INDICATOR
                val metrics = when (source) {
                    GlyphPersistentSource.MUSIC_VISUALIZATION -> musicOutputMetrics
                    GlyphPersistentSource.VOLUME_INDICATOR -> volumeOutputMetrics
                    else -> null
                }
                try {
                    withGlyphPreviewHardware(app, streamMetrics = metrics) { hardware, physical ->
                        if (physical) holdGlyphFrames(hardware, frames, metrics,
                            trackedSource = source, nowMillis = SystemClock::elapsedRealtime)
                        else throw IOException("Persistent Glyph transport unavailable")
                    }
                } catch (error: Exception) {
                    if (volume && error !is kotlinx.coroutines.CancellationException)
                        Log.w("GlyphVolume", "Transport failed; shared bounded recovery applies", error)
                    throw error
                } finally {
                    if (volume) Log.d("GlyphVolume", "Transport released: opens=${volumeOutputMetrics.opened.get()} " +
                        "closes=${volumeOutputMetrics.closed.get()} writes=${volumeOutputMetrics.writes.get()} " +
                        "failed=${volumeOutputMetrics.failedWrites.get()} conflated=${volumeOutputMetrics.conflated.get()}; API completions only")
                }
            }
        }
    }

    fun setPersistentFrame(source: GlyphPersistentSource, frame: GlyphFrame?) =
        coordinator.setPersistentFrame(source, frame)

    fun setMusicFrame(frame: GlyphFrame?, releaseReason: String = "released") =
        coordinator.setPersistentFrame(GlyphPersistentSource.MUSIC_VISUALIZATION, frame,
            keepOff = frame != null, releaseReason = releaseReason)

    fun setVolumeFrame(frame: GlyphFrame?, expiresAtMs: Long?) =
        coordinator.setPersistentFrame(GlyphPersistentSource.VOLUME_INDICATOR, frame, expiresAtMs = expiresAtMs)

    fun musicPresentationChanges() = coordinator.presentationState(GlyphPersistentSource.MUSIC_VISUALIZATION)
    val musicPresentationEpoch: Long get() = coordinator.musicPresentationEpoch
    fun canPresentMusic() = coordinator.canPresent(GlyphPersistentSource.MUSIC_VISUALIZATION)

    suspend fun playDiagnostic(action: suspend () -> Unit): GlyphPlaybackResult =
        coordinator.playDiagnostic(action)

    suspend fun play(action: suspend (Int) -> Unit): GlyphPlaybackResult = coordinator.play(action)

    suspend fun <T> withCallPriority(action: suspend () -> T): T = coordinator.withCallPriority(action)

    suspend fun playCall(action: suspend (Int) -> Unit): GlyphPlaybackResult = coordinator.playCall(action)

    suspend fun tryPlay(action: suspend (Int) -> Unit): GlyphPlaybackResult? = coordinator.tryPlay(action)

    companion object {
        @Volatile private var instance: GlyphController? = null

        fun get(context: Context): GlyphController = instance ?: synchronized(this) {
            instance ?: GlyphController(context).also { instance = it }
        }
    }
}
