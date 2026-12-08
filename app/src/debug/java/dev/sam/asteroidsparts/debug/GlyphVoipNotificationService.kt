package dev.sam.asteroidsparts.debug

import android.app.Notification
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.sam.asteroidsparts.features.glyph.calls.GlyphVoipMonitor
import dev.sam.asteroidsparts.features.glyph.engine.withGlyphPreviewHardware

/** System-bound, user-authorized development host. No foreground service or root needed. */
class GlyphVoipNotificationService : NotificationListenerService() {
    private var monitor: GlyphVoipMonitor? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (monitor == null) monitor = GlyphVoipMonitor(this) { action ->
            withGlyphPreviewHardware(applicationContext, action)
        }
        monitor?.connect()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.user != Process.myUserHandle()) return
        val n = sbn.notification
        val type = n.extras?.let { if (it.containsKey(Notification.EXTRA_CALL_TYPE)) it.getInt(Notification.EXTRA_CALL_TYPE) else null }
        monitor?.post(sbn.key, sbn.packageName, type, n.category == Notification.CATEGORY_CALL,
            n.fullScreenIntent != null, n.flags and Notification.FLAG_GROUP_SUMMARY != 0)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) { monitor?.remove(sbn.key) }
    override fun onListenerDisconnected() { monitor?.disconnect(); super.onListenerDisconnected() }
    override fun onDestroy() { monitor?.close(); monitor = null; super.onDestroy() }
}
