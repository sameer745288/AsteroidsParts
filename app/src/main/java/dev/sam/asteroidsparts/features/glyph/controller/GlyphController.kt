package dev.sam.asteroidsparts.features.glyph.controller

import android.app.AlarmManager
import java.time.Instant
import java.time.ZoneId
import dev.sam.asteroidsparts.features.glyph.schedule.ScheduleStatus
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
import dev.sam.asteroidsparts.features.glyph.engine.glyphTorchPreviewOnly
import dev.sam.asteroidsparts.features.glyph.engine.withGlyphPreviewHardware
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Shared by every Glyph Activity and future event controllers, in the application process. */
internal class GlyphController private constructor(context: Context) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settings = GlyphSettingsRepository.get(app)
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val alarms = requireNotNull(app.getSystemService(AlarmManager::class.java))
    private val runtime = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE)
    val policy: StateFlow<GlyphRuntimePolicy> = runtime
    private val status = MutableStateFlow(ScheduleStatus())
    val schedule: StateFlow<ScheduleStatus> = status
    private val boundary = AlarmManager.OnAlarmListener { refresh() }
    @Volatile private var evaluatedAt = Long.MAX_VALUE
    @Volatile private var deadline = Long.MIN_VALUE

    private val coordinator = GlyphPlaybackCoordinator(policy, checkDeadline = ::checkDeadline, nowMillis = SystemClock::elapsedRealtime)
    val torchState = coordinator.torchState
    val torchPreviewOnly: Boolean get() = app.glyphTorchPreviewOnly()
    // The pending startup tap belongs to the process, not a short-lived TileService binding.
    private val torchTileTap = TorchTileTap(scope, settings.state) {
        // Re-evaluate the latest saved policy before honoring a deferred user request.
        refresh()
        coordinator.toggleTorch()
    }

    fun toggleTorch() {
        torchTileTap.cancel()
        coordinator.toggleTorch()
    }

    fun toggleTorchFromTile() = torchTileTap.submit()

    fun turnOffTorch() {
        torchTileTap.cancel()
        coordinator.clearTorch()
    }

    fun currentTorchState() = coordinator.currentTorchState()

    @Synchronized
    fun refresh() {
        val saved = (settings.state.value as? GlyphSettingsState.Ready)?.settings
        val now = System.currentTimeMillis()
        val result = saved?.schedule?.evaluate(Instant.ofEpochMilli(now), ZoneId.systemDefault()) ?: ScheduleStatus()
        if (status.value.next != null) alarms.cancel(boundary)
        result.next?.let {
            // A process-bound listener never wakes the phone. No special access is requested.
            try {
                alarms.setExact(AlarmManager.RTC, it.toEpochMilli(), "Glyph schedule", boundary, null)
            } catch (_: SecurityException) {
                alarms.set(AlarmManager.RTC, it.toEpochMilli(), "Glyph schedule", boundary, null)
            }
        }
        evaluatedAt = now
        deadline = result.next?.toEpochMilli() ?: Long.MAX_VALUE
        status.value = result
        val nextPolicy = GlyphRuntimePolicy.evaluate(saved, power.isPowerSaveMode, result.paused)
        runtime.value = nextPolicy
        if (nextPolicy is GlyphRuntimePolicy.Blocked) coordinator.clearTorch()
        coordinator.expireTorch()
    }

    private fun checkDeadline() {
        val now = System.currentTimeMillis()
        if (now < evaluatedAt || now >= deadline) refresh()
        coordinator.expireTorch()
    }

    init {
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        }, Context.RECEIVER_NOT_EXPORTED)
        scope.launch {
            settings.state.distinctUntilChanged { before, after ->
                val a = (before as? GlyphSettingsState.Ready)?.settings
                val b = (after as? GlyphSettingsState.Ready)?.settings
                a != null && b != null && a.schedule == b.schedule && a.enabled == b.enabled &&
                    a.batterySaver == b.batterySaver && a.brightnessLevel == b.brightnessLevel
            }.collect { refresh() }
        }
    }

    private val cellularState = MutableStateFlow(false)
    val cellularRinging: StateFlow<Boolean> = cellularState
    val callReserved: StateFlow<Boolean> = coordinator.callReserved
    fun setCellularRinging(ringing: Boolean) { cellularState.value = ringing }

    val musicOutputMetrics = GlyphStreamMetrics()
    val volumeOutputMetrics = GlyphStreamMetrics()

    init { scope.launch { coordinator.maintainTorchTimeout() } }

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
                        if (physical || (source == GlyphPersistentSource.GLYPH_TORCH && torchPreviewOnly)) holdGlyphFrames(hardware, frames, metrics,
                            trackedSource = source, nowMillis = SystemClock::elapsedRealtime)
                        else throw IOException("Persistent Glyph transport unavailable")
                    }
                } catch (error: Exception) {
                    if (volume && error !is kotlinx.coroutines.CancellationException)
                        Log.w("GlyphVolume", "Transport failed; shared bounded recovery applies", error)
                    throw error
                } finally {
                    if (volume && LEGACY_DIAGNOSTICS) Log.d("GlyphVolume", "Transport released: opens=${volumeOutputMetrics.opened.get()} " +
                        "closes=${volumeOutputMetrics.closed.get()} writes=${volumeOutputMetrics.writes.get()} " +
                        "failed=${volumeOutputMetrics.failedWrites.get()} conflated=${volumeOutputMetrics.conflated.get()}; API completions only")
                }
            }
        }
    }

    fun transportChanged() {
        refresh()
        coordinator.invalidateTransport()
    }

    /** Recheck after a potentially slow bind. Never use Binder to query power per frame. */
    fun eligibleForOutput(level: Int): Boolean {
        checkDeadline()
        return (policy.value as? GlyphRuntimePolicy.Allowed)?.brightnessLevel == level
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

    suspend fun <T> withPreviewAudio(action: suspend () -> T): T = coordinator.withPreviewAudio(action)

    suspend fun playDiagnostic(action: suspend () -> Unit): GlyphPlaybackResult =
        coordinator.playDiagnostic(action)

    suspend fun play(action: suspend (Int) -> Unit): GlyphPlaybackResult = coordinator.play(action)

    suspend fun <T> withCallPriority(action: suspend () -> T): T = coordinator.withCallPriority(action)

    suspend fun playCall(action: suspend (Int) -> Unit): GlyphPlaybackResult = coordinator.playCall(action)

    suspend fun tryPlay(action: suspend (Int) -> Unit): GlyphPlaybackResult? = coordinator.tryPlay(action)

    companion object {
        @Volatile private var instance: GlyphController? = null

        fun get(context: Context): GlyphController = instance?.also { it.checkDeadline() } ?: synchronized(this) {
            instance ?: GlyphController(context).also { instance = it }
        }
    }
}
