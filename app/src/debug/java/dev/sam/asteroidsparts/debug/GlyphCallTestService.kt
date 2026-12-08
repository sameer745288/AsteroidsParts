package dev.sam.asteroidsparts.debug

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import dev.sam.asteroidsparts.features.glyph.calls.GlyphCallMonitor
import dev.sam.asteroidsparts.features.glyph.engine.withGlyphPreviewHardware

/** Temporary opt-in process host for the ordinary debug APK; not shipped in release. */
class GlyphCallTestService : Service() {
    private var monitor: GlyphCallMonitor? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = requireNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Glyph call diagnostics",
            NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0,
            Intent(this, GlyphCallTestService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 1,
            Intent(this, GlyphDiagnosticsActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Glyph call test active")
            .setContentText("Listening for cellular calls")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
        startForeground(603, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (monitor == null) {
            monitor = GlyphCallMonitor(this) { action ->
                withGlyphPreviewHardware(applicationContext, action)
            }.also { if (!it.start()) stopSelf() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        monitor?.close()
        monitor = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "glyph_call_debug"
        const val ACTION_STOP = "dev.sam.asteroidsparts.debug.STOP_CALL_TEST"
    }
}
