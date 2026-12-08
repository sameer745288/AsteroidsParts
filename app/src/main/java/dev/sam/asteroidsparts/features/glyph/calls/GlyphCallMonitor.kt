package dev.sam.asteroidsparts.features.glyph.calls

import android.content.Context
import android.os.PowerManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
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

/** Public telephony event source for the current default voice subscription. Main-thread lifecycle. */
internal class GlyphCallMonitor(
    context: Context,
    private val withHardware: suspend (suspend (GlyphHardware, Boolean) -> Unit) -> Unit,
) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val power = requireNotNull(app.getSystemService(PowerManager::class.java))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ringing = MutableStateFlow(false)
    private var telephony: TelephonyManager? = null
    private val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            if (telephony == null) return
            Log.d(TAG, "Call state=$state")
            ringing.value = state == TelephonyManager.CALL_STATE_RINGING
        }
    }

    fun start(): Boolean {
        if (telephony != null) return true
        val base = app.getSystemService(TelephonyManager::class.java) ?: return false
        val sub = SubscriptionManager.getDefaultVoiceSubscriptionId()
        val manager = if (SubscriptionManager.isValidSubscriptionId(sub)) base.createForSubscriptionId(sub) else base
        telephony = manager
        try {
            manager.registerTelephonyCallback(app.mainExecutor, callback)
        } catch (error: Exception) {
            telephony = null
            Log.w(TAG, "Call registration failed", error)
            return false
        }
        scope.launch {
            combine(ringing, repository.state, controller.policy) { isRinging, state, policy ->
                CallPlaybackConfig.resolve(isRinging, (state as? GlyphSettingsState.Ready)?.settings, policy)
            }.distinctUntilChanged().collectLatest { config ->
                if (config != null) play(config)
            }
        }
        Log.i(TAG, "Call monitor registered (default voice subscription)")
        return true
    }

    private suspend fun play(config: CallPlaybackConfig) {
        try {
            val path = GlyphPreviewSource.resolve("call", config.pattern).path
            val animation = withContext(Dispatchers.IO) {
                app.assets.open(path).reader().use { GlyphAnimation.parseCsv(it) }
            }
            // Bound each session; re-open between cycles so the adapter can release its wake lock.
            require(animation.frameCount <= 30 * GlyphAnimation.FPS)
            while (currentCoroutineContext().isActive) {
                val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AsteroidsParts:CallPulse")
                val result = try {
                    wake.acquire(35_000L)
                    // Wait for the current owner, but cancel the wait as soon as ringing ends.
                    withTimeoutOrNull(32_000L) {
                        controller.play { level ->
                            withHardware { hardware, physical ->
                                check(physical) { "Physical Glyph transport unavailable" }
                                GlyphPlaybackEngine(hardware).play(animation, level, reverse = config.reverse)
                            }
                        }
                    }
                } finally { if (wake.isHeld) wake.release() }
                if (result != GlyphPlaybackResult.Completed) {
                    Log.d(TAG, "Call playback ended: $result")
                    return
                }
                delay(100)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { Log.w(TAG, "Call playback failed", error) }
        finally { Log.d(TAG, "Call playback released") }
    }

    fun close() {
        val manager = telephony
        telephony = null
        try { manager?.unregisterTelephonyCallback(callback) }
        catch (error: Exception) { Log.w(TAG, "Call unregister failed", error) }
        finally { scope.cancel() }
    }
    private companion object { const val TAG = "GlyphCalls" }
}
