package dev.sam.asteroidsparts.features.glyph.runtime

import android.app.Notification
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import android.app.NotificationManager
import android.content.ComponentName
import android.os.Process
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.sam.asteroidsparts.features.glyph.calls.GlyphVoipMonitor
import dev.sam.asteroidsparts.features.glyph.engine.withGlyphPreviewHardware
import dev.sam.asteroidsparts.features.glyph.notifications.EssentialNotificationSignal
import dev.sam.asteroidsparts.features.glyph.notifications.GlyphEssentialNotificationMonitor
import dev.sam.asteroidsparts.features.glyph.notifications.GlyphNotificationMonitor
import dev.sam.asteroidsparts.features.glyph.notifications.NotificationSignal
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.ObservedNotificationChannel
import dev.sam.asteroidsparts.features.glyph.progress.GlyphProgressNotificationMonitor
import dev.sam.asteroidsparts.features.glyph.progress.GlyphMediaProgressMonitor
import dev.sam.asteroidsparts.features.glyph.progress.ProgressNotificationSignal
import dev.sam.asteroidsparts.features.glyph.volume.GlyphVolumeMonitor

/** Shared, system-bound listener for calls and normal notifications. */
abstract class GlyphEventListener : NotificationListenerService() {
    protected abstract val hostVolume: Boolean
    protected abstract fun supported(): Boolean
    protected open val available: StateFlow<Boolean> = MutableStateFlow(true)
    private var observationJob: Job? = null
    private var connected = false
    private var monitor: GlyphVoipMonitor? = null
    private var notifications: GlyphNotificationMonitor? = null
    private var essential: GlyphEssentialNotificationMonitor? = null
    private var progress: GlyphProgressNotificationMonitor? = null
    private var media: GlyphMediaProgressMonitor? = null
    private var volume: GlyphVolumeMonitor? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        observationJob?.cancel()
        observationJob = MainScope().launch {
            combine(available, GlyphSettingsRepository.get(this@GlyphEventListener).state) { ready, state ->
                val saved = (state as? GlyphSettingsState.Ready)?.settings
                ready && (hostVolume || saved?.enabled == true && (saved.callEnabled ||
                    saved.notificationEnabled || saved.essentialRules.isNotEmpty() || saved.progressEnabled))
            }.distinctUntilChanged().collect { enabled ->
                if (enabled && supported()) {
                    try { connect() } catch (_: SecurityException) { disconnect() }
                } else disconnect()
            }
        }
    }

    private fun connect() {
        connected = true
        if (hostVolume && volume == null) volume = GlyphVolumeMonitor(this)
        volume?.connect()
        if (monitor == null) monitor = GlyphVoipMonitor(this) { action ->
            withGlyphPreviewHardware(applicationContext, action)
        }
        if (notifications == null) notifications = GlyphNotificationMonitor(this) { action ->
            withGlyphPreviewHardware(applicationContext, action)
        }
        if (essential == null) essential = GlyphEssentialNotificationMonitor(this)
        if (progress == null) progress = GlyphProgressNotificationMonitor(this)
        if (media == null) media = GlyphMediaProgressMonitor(this, ComponentName(this, javaClass))
        media?.connect()
        monitor?.connect()
        val existing = activeNotifications.orEmpty().filter { it.user == Process.myUserHandle() }
        notifications?.connect(existing.map { it.key })
        essential?.connect(existing.map(::essentialSignal))
        progress?.connect(existing.sortedWith(compareBy<StatusBarNotification> { it.postTime }
            .thenBy { it.key }).map(::progressSignal))
        val rankings = currentRanking
        GlyphSettingsRepository.get(this).recordNotificationChannels(existing.mapNotNull { sbn ->
            val ranking = Ranking()
            observation(sbn, ranking.takeIf { rankings?.getRanking(sbn.key, it) == true })
        })
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        if (!connected || sbn.user != Process.myUserHandle()) return
        essential?.post(essentialSignal(sbn))
        progress?.post(progressSignal(sbn))
        val n = sbn.notification
        val type = n.extras?.let { if (it.containsKey(Notification.EXTRA_CALL_TYPE)) it.getInt(Notification.EXTRA_CALL_TYPE) else null }
        val categoryCall = n.category == Notification.CATEGORY_CALL
        val summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        monitor?.post(sbn.key, sbn.packageName, type, categoryCall, n.fullScreenIntent != null, summary)
        val ranking = Ranking()
        val ranked = rankingMap.getRanking(sbn.key, ranking)
        val channel = observation(sbn, ranking.takeIf { ranked })
        if (channel != null) GlyphSettingsRepository.get(this).recordNotificationChannels(listOf(channel))
        notifications?.post(sbn.key, NotificationSignal(sbn.packageName,
            call = categoryCall || type != null || n.fullScreenIntent != null,
            ongoing = sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
            summary = summary,
            alerting = ranked && !ranking.isSuspended && ranking.importance >= NotificationManager.IMPORTANCE_DEFAULT,
            interruptionAllowed = ranked && ranking.matchesInterruptionFilter(),
            channelId = channel?.id))
    }

    private fun progressSignal(sbn: StatusBarNotification): ProgressNotificationSignal {
        val n = sbn.notification
        val extras = n.extras
        return ProgressNotificationSignal(
            key = sbn.key,
            packageName = sbn.packageName,
            current = extras?.getInt(Notification.EXTRA_PROGRESS, 0) ?: 0,
            maximum = extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0,
            indeterminate = extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) ?: false,
            call = n.category == Notification.CATEGORY_CALL ||
                extras?.containsKey(Notification.EXTRA_CALL_TYPE) == true || n.fullScreenIntent != null,
            summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
        )
    }

    private fun essentialSignal(sbn: StatusBarNotification): EssentialNotificationSignal {
        val n = sbn.notification
        val extras = n.extras
        val call = n.category == Notification.CATEGORY_CALL ||
            extras?.containsKey(Notification.EXTRA_CALL_TYPE) == true || n.fullScreenIntent != null
        val ongoing = sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0
        val summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val text = if (sbn.packageName == packageName || call || ongoing || summary) emptyList() else buildList {
            for (key in listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG,
                Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT)) {
                extras?.getCharSequence(key)?.toString()?.let { add(it) }
            }
            extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it.toString()) }
        }.distinct()
        // System postTime is wall-clock time. Convert age once into elapsed time so
        // timeout calculations include deep sleep and do not depend on subsequent clock changes.
        val age = (System.currentTimeMillis() - sbn.postTime).coerceAtLeast(0L)
        return EssentialNotificationSignal(sbn.key, sbn.packageName, n.channelId, text, call, ongoing, summary,
            postedAtElapsedMillis = SystemClock.elapsedRealtime() - age)
    }

    private fun observation(sbn: StatusBarNotification, ranking: Ranking?): ObservedNotificationChannel? {
        if (sbn.packageName == packageName) return null
        val channel = ranking?.channel
        val id = channel?.id ?: sbn.notification.channelId ?: return null
        if (id.isBlank()) return null
        return ObservedNotificationChannel(sbn.packageName, id, channel?.name?.toString().orEmpty())
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (!connected || sbn.user != Process.myUserHandle()) return
        monitor?.remove(sbn.key); notifications?.remove(sbn.key); essential?.remove(sbn.key)
        progress?.remove(sbn.key)
    }
    override fun onListenerDisconnected() {
        observationJob?.cancel()
        disconnect()
        super.onListenerDisconnected()
    }

    private fun disconnect() {
        connected = false
        volume?.disconnect()
        monitor?.disconnect()
        notifications?.disconnect()
        essential?.disconnect()
        progress?.disconnect()
        media?.disconnect()
        if (!hostVolume) disposeMonitors()
    }

    override fun onDestroy() {
        observationJob?.cancel()
        disposeMonitors()
        super.onDestroy()
    }

    private fun disposeMonitors() {
        volume?.close(); volume = null
        monitor?.close(); monitor = null
        notifications?.close(); notifications = null
        essential?.close(); essential = null
        progress?.close(); progress = null
        media?.close(); media = null
    }
}
