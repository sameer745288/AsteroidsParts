package dev.sam.glyphengine

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.UserManager
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphContract

/** Glyph fill light and countdown for the ROM's Nothing Camera. Nothing else may use it. */
class CameraLightService : Service() {
    private var connection: Connection? = null

    private val stopOutput = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = detach()
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(stopOutput, IntentFilter(Intent.ACTION_SHUTDOWN).apply {
            addAction(Intent.ACTION_USER_BACKGROUND)
        }, RECEIVER_NOT_EXPORTED)
    }

    override fun onBind(intent: Intent): IBinder? {
        val users = getSystemService(UserManager::class.java) ?: return null
        if (!users.isUserUnlocked || !users.isUserForeground ||
            !packageManager.hasSystemFeature("dev.sam.asteroidsparts.GLYPH_HOST")) return null
        val camera = try {
            packageManager.getApplicationInfo(CAMERA, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        val image = (applicationInfo.flags and camera.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val trusted = packageManager.getPackagesForUid(camera.uid)?.singleOrNull() == CAMERA
        if (!GlyphContract.supported(Build.DEVICE, Build.MODEL, users.isSystemUser,
                image, trusted, applicationInfo.enabled)) return null
        return Connection(camera.uid).also { connection = it }
    }

    override fun onUnbind(intent: Intent): Boolean {
        detach()
        return false
    }

    override fun onDestroy() {
        detach()
        unregisterReceiver(stopOutput)
        super.onDestroy()
    }

    private fun detach() {
        connection?.retire()
        connection = null
    }

    private class Connection(private val uid: Int) : ICameraLights.Stub() {
        private var retired = false

        @Synchronized
        override fun request(session: IBinder, light: Int, code: Int) {
            if (retired || Binder.getCallingUid() != uid) return
            GlyphOutput.camera.request(session, CameraPattern.of(light, code))
        }

        @Synchronized
        override fun close(session: IBinder) {
            if (retired || Binder.getCallingUid() != uid) return
            GlyphOutput.camera.request(session, null)
        }

        /** Also runs when the camera process dies. */
        @Synchronized
        fun retire() {
            retired = true
            GlyphOutput.camera.clear()
        }
    }

    private companion object {
        const val CAMERA = "com.nothing.camera"
    }
}
