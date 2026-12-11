package dev.sam.asteroidsparts.features.glyph.progress

import android.content.Context
import android.os.SystemClock
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Listener-scoped progress tracking on the main thread. Publishes desired frames through the shared controller. */
internal class GlyphProgressNotificationMonitor(context: Context) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val tracker = NotificationProgressTracker(app.packageName)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var closed = false
    private var connected = false
    private var pendingClear: Job? = null
    private val grace = NotificationProgressGrace()
    private var scheduledDeadline: Long? = null
    private var lastReport: Pair<Int, Int?>? = null

    init {
        scope.launch { repository.state.collect { refresh() } }
        scope.launch { controller.policy.collect { refresh() } }
    }

    fun connect(existing: List<ProgressNotificationSignal>) {
        if (closed) return
        connected = true
        grace.reset()
        tracker.connect(existing)
        Log.d(TAG, "Connected")
        refresh()
    }

    fun post(signal: ProgressNotificationSignal) {
        if (closed) return
        grace.posted(signal.key)
        tracker.post(signal)
        refresh()
    }

    fun remove(key: String) {
        if (closed) return
        val previous = tracker.snapshot().selected
        tracker.remove(key)
        if (tracker.snapshot().selected == null) grace.removed(previous, key, SystemClock.elapsedRealtime())
        refresh()
    }

    fun disconnect() {
        if (closed) return
        connected = false
        grace.reset()
        tracker.disconnect()
        refresh()
    }

    fun close() {
        if (closed) return
        disconnect()
        closed = true
        scope.cancel()
    }

    private fun refresh() {
        if (closed) return
        val settings = (repository.state.value as? GlyphSettingsState.Ready)?.settings
        // Keep the active snapshot even while disabled so enabling does not require
        // an app to post again. The controller will enforce runtime policy at output.
        val snapshot = if (settings?.enabled == true && settings.progressEnabled) tracker.snapshot()
            else NotificationProgressSnapshot(0, null)
        val now = SystemClock.elapsedRealtime()
        val enabled = connected && settings?.enabled == true && settings.progressEnabled &&
            controller.policy.value is GlyphRuntimePolicy.Allowed
        val selected = grace.resolve(snapshot.selected, enabled, now)
        publish(if (settings != null) notificationProgressFrame(selected, settings.progressStrip, settings.progressDirection) else null)
        val deadline = grace.deadlineMs
        if (scheduledDeadline != deadline) {
            pendingClear?.cancel(); pendingClear = null
            scheduledDeadline = deadline
            if (deadline != null) pendingClear = scope.launch {
                delay((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L))
                pendingClear = null
                scheduledDeadline = null
                refresh()
            }
        }
        val report = snapshot.activeCount to snapshot.selected?.percent
        if (report == lastReport) return
        lastReport = report
        val percent = report.second?.let { "$it%" } ?: "none"
        // Do not log notification keys, app identities or message content.
        Log.d(TAG, "Eligible progress notifications=${report.first}; selected progress=$percent")
    }

    private fun publish(frame: GlyphFrame?) {
        controller.setPersistentFrame(GlyphPersistentSource.NOTIFICATION_PROGRESS, frame)
    }

    private companion object {
        const val TAG = "GlyphProgress"
    }
}
