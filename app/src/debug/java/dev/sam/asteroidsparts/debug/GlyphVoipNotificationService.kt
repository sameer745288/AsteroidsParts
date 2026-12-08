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
        notifications?.connect(activeNotifications.orEmpty().filter { it.user == Process.myUserHandle() }.map { it.key })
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
        notifications?.post(sbn.key, NotificationSignal(sbn.packageName,
            call = categoryCall || type != null || n.fullScreenIntent != null,
            ongoing = sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
            summary = summary,
            alerting = ranked && !ranking.isSuspended && ranking.importance >= NotificationManager.IMPORTANCE_DEFAULT,
            interruptionAllowed = ranked && ranking.matchesInterruptionFilter()))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.user != Process.myUserHandle()) return
        monitor?.remove(sbn.key); notifications?.remove(sbn.key)
    }
    override fun onListenerDisconnected() { monitor?.disconnect(); notifications?.disconnect(); super.onListenerDisconnected() }
    override fun onDestroy() { monitor?.close(); monitor = null; notifications?.close(); notifications = null; super.onDestroy() }
}
