package dev.sam.asteroidsparts.debug

import android.app.Notification
import android.app.NotificationManager
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.sam.asteroidsparts.features.glyph.calls.GlyphVoipMonitor
import dev.sam.asteroidsparts.features.glyph.engine.withGlyphPreviewHardware
import dev.sam.asteroidsparts.features.glyph.notifications.GlyphNotificationMonitor
import dev.sam.asteroidsparts.features.glyph.notifications.NotificationSignal
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.ObservedNotificationChannel

/** Shared, system-bound development listener for calls and normal notifications. */
class GlyphVoipNotificationService : NotificationListenerService() {
    private var monitor: GlyphVoipMonitor? = null
    private var notifications: GlyphNotificationMonitor? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (monitor == null) monitor = GlyphVoipMonitor(this) { action ->
            withGlyphPreviewHardware(applicationContext, action)
        }
        if (notifications == null) notifications = GlyphNotificationMonitor(this) { action ->
            withGlyphPreviewHardware(applicationContext, action)
        }
        monitor?.connect()
        val existing = activeNotifications.orEmpty().filter { it.user == Process.myUserHandle() }
        notifications?.connect(existing.map { it.key })
        val rankings = currentRanking
        GlyphSettingsRepository.get(this).recordNotificationChannels(existing.mapNotNull { sbn ->
            val ranking = Ranking()
            observation(sbn, ranking.takeIf { rankings?.getRanking(sbn.key, it) == true })
        })
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        if (sbn.user != Process.myUserHandle()) return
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

    private fun observation(sbn: StatusBarNotification, ranking: Ranking?): ObservedNotificationChannel? {
        if (sbn.packageName == packageName) return null
        val channel = ranking?.channel
        val id = channel?.id ?: sbn.notification.channelId ?: return null
        if (id.isBlank()) return null
        return ObservedNotificationChannel(sbn.packageName, id, channel?.name?.toString().orEmpty())
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.user != Process.myUserHandle()) return
        monitor?.remove(sbn.key); notifications?.remove(sbn.key)
    }
    override fun onListenerDisconnected() { monitor?.disconnect(); notifications?.disconnect(); super.onListenerDisconnected() }
    override fun onDestroy() { monitor?.close(); monitor = null; notifications?.close(); notifications = null; super.onDestroy() }
}
