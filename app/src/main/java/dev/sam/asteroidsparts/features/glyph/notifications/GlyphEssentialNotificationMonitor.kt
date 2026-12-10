package dev.sam.asteroidsparts.features.glyph.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationTimeout
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Listener-scoped matching; the process controller is the only hardware owner. */
internal class GlyphEssentialNotificationMonitor(context: Context) {
    private val app = context.applicationContext
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val tracker = EssentialNotificationTracker(app.packageName)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val matches = MutableStateFlow<Set<String>>(emptySet())
    val matchingKeys: StateFlow<Set<String>> = matches
    private val alarm = requireNotNull(app.getSystemService(AlarmManager::class.java))
    private val timeoutAction = "${app.packageName}.ESSENTIAL_GLYPH_TIMEOUT"
    private val alarmIntent = PendingIntent.getBroadcast(app, 0, Intent(timeoutAction).setPackage(app.packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private var timeoutJob: Job? = null
    private var scheduledDeadline: Long? = null
    private var closed = false
    private var lightingCount = 0
    private val timeoutReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == timeoutAction && !closed) {
                scheduledDeadline = null
                timeoutJob?.cancel()
                refresh()
            }
        }
    }

    init {
        app.registerReceiver(timeoutReceiver, IntentFilter(timeoutAction), Context.RECEIVER_NOT_EXPORTED)
        scope.launch { repository.state.collect { refresh() } }
    }

    fun connect(existing: List<EssentialNotificationSignal>) {
        tracker.connect(existing)
        refresh()
        Log.d(TAG, "Connected; matching active notifications=${matches.value.size}")
    }

    fun post(signal: EssentialNotificationSignal) { tracker.post(signal); refresh() }
    fun remove(key: String) { tracker.remove(key); refresh() }
    fun disconnect() { tracker.disconnect(); refresh() }
    fun close() {
        if (closed) return
        disconnect()
        closed = true
        scope.cancel()
        alarm.cancel(alarmIntent)
        alarmIntent.cancel()
        app.unregisterReceiver(timeoutReceiver)
    }

    private fun scheduleTimeout(deadline: Long?) {
        if (scheduledDeadline == deadline) return
        timeoutJob?.cancel()
        timeoutJob = null
        alarm.cancel(alarmIntent)
        scheduledDeadline = deadline
        if (deadline == null) return
        // Coroutine handles the normal awake case. A best-effort wakeup alarm backs it
        // up during suspend/Doze, without keeping the CPU awake for the whole interval.
        alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, alarmIntent)
        timeoutJob = scope.launch {
            delay((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L))
            scheduledDeadline = null
            timeoutJob = null
            alarm.cancel(alarmIntent)
            refresh()
        }
    }

    private fun refresh() {
        if (closed) return
        val settings = (repository.state.value as? GlyphSettingsState.Ready)?.settings
        val rules = settings?.essentialRules.orEmpty()
        val next = tracker.matchingKeys(rules)
        val lighting = tracker.lighting(rules,
            settings?.essentialTimeout ?: EssentialNotificationTimeout.DEFAULT,
            SystemClock.elapsedRealtime())
        controller.setPersistentFrame(GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS,
            essentialNotificationFrame(lighting.keys))
        scheduleTimeout(lighting.nextDeadlineElapsedMillis)
        if (lightingCount != lighting.keys.size) {
            lightingCount = lighting.keys.size
            Log.d(TAG, "Lighting eligible notifications=$lightingCount")
        }
        if (next != matches.value) {
            matches.value = next
            // Never log notification keys, package names, title, body or rule keywords.
            Log.d(TAG, "Matching active notifications=${next.size}")
        }
    }

    private companion object { const val TAG = "GlyphEssential" }
}
