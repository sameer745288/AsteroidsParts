package dev.sam.asteroidsparts.features.glyph.volume

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect

/** Shares a notification listener in debug and uses the runtime host on ROM. No FGS/capture/wake lock of its own.
 * Local stream observation itself needs no notification access.
 * Main-thread confined. Observer exists only while connected, enabled and policy-allowed.
 */
internal class GlyphVolumeMonitor(context: Context) : AutoCloseable {
    private val controller = GlyphController.get(context)
    private val repository = GlyphSettingsRepository.get(context)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var closed = false
    private var lastChangeLogAt: Long? = null
    private var lastDuplicateLogAt: Long? = null
    private val expiry = Runnable { monitor.tick(); schedule() }
    private val monitor = VolumeIndicatorMonitor(
        AndroidMediaVolumeEventSource(context), SystemClock::elapsedRealtime,
        publish = controller::setVolumeFrame, report = ::report, onChanged = ::schedule,
    )

    init {
        scope.launch {
            combine(repository.state, controller.policy) { state, policy ->
                val settings = (state as? GlyphSettingsState.Ready)?.settings
                Triple(settings?.volumeIndicatorEnabled == true, policy is GlyphRuntimePolicy.Allowed,
                    settings?.volumeIndicatorStyle ?: VolumeIndicatorStyle.FRACTIONAL_FILL)
            }.collect { (enabled, allowed, style) -> monitor.update(enabled, allowed, style) }
        }
    }

    fun connect() {
        if (closed) return
        status = "Listener connected; waiting for enabled volume preference and allowed policy"
        monitor.start()
        if (dev.sam.asteroidsparts.BuildConfig.DEBUG) Log.d(TAG, "Listener connected; volume independent of music/progress")
    }

    fun disconnect() {
        if (closed) return
        monitor.stop()
        handler.removeCallbacks(expiry)
        status = "Listener disconnected; volume output released"
        if (dev.sam.asteroidsparts.BuildConfig.DEBUG) Log.d(TAG, status)
    }

    private fun schedule() {
        handler.removeCallbacks(expiry)
        if (!closed) monitor.deadlineMs?.let {
            handler.postDelayed(expiry, (it - SystemClock.elapsedRealtime()).coerceAtLeast(1))
        }
    }

    private fun report(message: String) {
        status = message
        val now = SystemClock.elapsedRealtime()
        // Bound logs during long button holds; lifecycle/expiry/failure remain immediate.
        if (message.startsWith("changed")) {
            if (lastChangeLogAt?.let { now - it < 250 } == true) return
            lastChangeLogAt = now
        } else if (message.startsWith("duplicate")) {
            if (lastDuplicateLogAt?.let { now - it < 1000 } == true) return
            lastDuplicateLogAt = now
        }
        if (dev.sam.asteroidsparts.BuildConfig.DEBUG) Log.d(TAG, message)
    }

    override fun close() {
        if (closed) return
        disconnect()
        closed = true
        monitor.close()
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
    }

    companion object {
        private const val TAG = "GlyphVolume"
        var status = "Notification listener not connected"
            private set
    }
}
