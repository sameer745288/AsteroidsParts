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
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphSessionOwner
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphHardware
import java.io.FileInputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Bound only. The product must establish exclusive ownership before enabling the component. */
class GlyphEngineService : Service() {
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
        val peer = try {
            packageManager.getApplicationInfo(GlyphContract.CLIENT, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        val image = (applicationInfo.flags and peer.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val trusted = applicationInfo.uid != peer.uid &&
            packageManager.checkSignatures(applicationInfo.uid, peer.uid) == PackageManager.SIGNATURE_MATCH &&
            packageManager.getPackagesForUid(peer.uid)?.singleOrNull() == GlyphContract.CLIENT
        if (!GlyphContract.supported(Build.DEVICE, Build.MODEL, users.isSystemUser,
                image, trusted, applicationInfo.enabled)) return null
        return Connection(peer.uid).also { connection = it }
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

    private class Connection(private val uid: Int) : IGlyphEngine.Stub() {
        @Volatile private var retired = false
        @Volatile private var current: IBinder? = null
        private var death: IBinder.DeathRecipient? = null

        private fun authorized() = !retired && Binder.getCallingUid() == uid

        override fun recoverIdle() = authorized() && driver.recoverIdle()

        override fun protocol() = if (authorized()) GlyphContract.VERSION else 0

        @Synchronized
        override fun acquire(lease: IBinder): Boolean {
            if (!authorized() || current != null) return false
            val recipient = IBinder.DeathRecipient { abandon(lease) }
            lease.linkToDeath(recipient, 0)
            if (!driver.acquire(lease)) {
                lease.unlinkToDeath(recipient, 0)
                return false
            }
            current = lease
            death = recipient
            if (retired || !lease.isBinderAlive) {
                abandon(lease)
                return false
            }
            return true
        }

        @Synchronized
        override fun frame(lease: IBinder, channels: IntArray, level: Int): Boolean =
            authorized() && current === lease && driver.render(lease, channels, level)

        @Synchronized
        override fun release(lease: IBinder) = authorized() && abandon(lease)

        @Synchronized
        private fun abandon(lease: IBinder): Boolean {
            if (current !== lease) return false
            current = null
            death?.let { runCatching { lease.unlinkToDeath(it, 0) } }
            death = null
            return driver.release(lease)
        }

        fun retire() {
            retired = true
            // No filesystem calls from the service main thread. A pending release retains
            // exclusive ownership, even if Android constructs a new Service instance.
            if (current != null) cleanup.execute { synchronized(this) { current?.let { abandon(it) } } }
        }
    }

    private companion object {
        // No fallback to unguarded sysfs or the legacy mmap device on an old kernel.
        val driver = GlyphSessionOwner(
            openGuard = { FileInputStream("/dev/aw20036_lease") },
            create = { Phone3aGlyphHardware() },
        )
        // Only one token can be active. A newer retire can exist only if an older
        // queued token has already been released (for example by Binder death).
        val cleanup = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(1), ThreadPoolExecutor.DiscardOldestPolicy())
    }
}
