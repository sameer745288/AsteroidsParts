package dev.sam.asteroidsparts.features.glyph.progress

import android.content.Context
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Listener-scoped progress tracking on the main thread. Hardware output is a separate stage. */
internal class GlyphProgressNotificationMonitor(context: Context) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val tracker = NotificationProgressTracker(app.packageName)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var closed = false
    private var lastReport: Pair<Int, Int?>? = null

    init { scope.launch { repository.state.collect { refresh() } } }

    fun connect(existing: List<ProgressNotificationSignal>) {
        if (closed) return
        tracker.connect(existing)
        Log.d(TAG, "Connected")
        refresh()
    }

    fun post(signal: ProgressNotificationSignal) {
        if (closed) return
        tracker.post(signal)
        refresh()
    }

    fun remove(key: String) {
        if (closed) return
        tracker.remove(key)
        refresh()
    }

    fun disconnect() {
        if (closed) return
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
        val report = snapshot.activeCount to snapshot.selected?.percent
        if (report == lastReport) return
        lastReport = report
        val percent = report.second?.let { "$it%" } ?: "none"
        // Do not log notification keys, app identities or message content.
        Log.d(TAG, "Eligible progress notifications=${report.first}; selected progress=$percent")
    }

    private companion object { const val TAG = "GlyphProgress" }
}
