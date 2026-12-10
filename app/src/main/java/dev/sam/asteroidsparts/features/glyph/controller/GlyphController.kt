package dev.sam.asteroidsparts.features.glyph.controller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.engine.holdGlyphFrame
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

    private val coordinator = GlyphPlaybackCoordinator(policy)

    init {
        scope.launch {
            coordinator.maintainPersistentOutput(onFailure = { error ->
                Log.w("GlyphController", "Persistent output failed", error)
            }) { frame, level ->
                withGlyphPreviewHardware(app) { hardware, physical ->
                    if (physical) holdGlyphFrame(hardware, frame, level)
                    else Log.d("GlyphController", "Persistent output is unavailable in this transport")
                }
            }
        }
    }

    fun setPersistentFrame(source: GlyphPersistentSource, frame: GlyphFrame?) =
        coordinator.setPersistentFrame(source, frame)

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
