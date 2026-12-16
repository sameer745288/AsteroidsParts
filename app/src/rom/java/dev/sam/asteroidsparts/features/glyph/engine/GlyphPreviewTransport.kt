package dev.sam.asteroidsparts.features.glyph.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import android.os.UserManager
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.runtime.GlyphRuntimeService
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.hardware.*
import dev.sam.glyphengine.IGlyphEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.flow.first
import java.io.IOException

private val component = ComponentName(GlyphContract.ENGINE, "dev.sam.glyphengine.GlyphEngineService")

internal fun Context.romSupported(): Boolean {
    if (!resources.getBoolean(R.bool.glyph_rom_enabled)) return false
    if (!packageManager.hasSystemFeature("dev.sam.asteroidsparts.GLYPH_HOST")) return false
    val users = getSystemService(UserManager::class.java) ?: return false
    if (!users.isUserUnlocked || !users.isUserForeground) return false
    val service = try {
        packageManager.getServiceInfo(component, 0)
    } catch (_: PackageManager.NameNotFoundException) {
        return false
    }
    val image = (applicationInfo.flags and service.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    val trusted = applicationInfo.uid != service.applicationInfo.uid && service.permission == "dev.sam.glyphengine.CONTROL" &&
        packageManager.checkSignatures(packageName, component.packageName) == PackageManager.SIGNATURE_MATCH
    return GlyphContract.supported(Build.DEVICE, Build.MODEL, users.isSystemUser, image, trusted,
        service.enabled && service.applicationInfo.enabled)
}

private class BinderLease(private val engine: IGlyphEngine) : GlyphLease {
    private val token = Binder()
    override fun acquire() = engine.acquire(token)
    override fun frame(channels: IntArray, level: Int) = engine.frame(token, channels, level)
    override fun release() = engine.release(token)
}

internal suspend fun withGlyphPreviewHardware(
    context: Context,
    action: suspend (GlyphHardware, Boolean) -> Unit,
) = withGlyphPreviewHardware(context, null, action)

/** One explicit binding per session. No fallback to the old ROM service. */
internal suspend fun withGlyphPreviewHardware(
    context: Context,
    @Suppress("UNUSED_PARAMETER") streamMetrics: GlyphStreamMetrics?,
    action: suspend (GlyphHardware, Boolean) -> Unit,
) = withContext(Dispatchers.Main.immediate) {
    if (!GlyphRuntimeService.ready.value || !context.romSupported()) return@withContext action(VisualOnlyGlyphHardware, false)
    val epoch = GlyphRuntimeService.generation.value
    val ready = CompletableDeferred<IGlyphEngine?>()
    val lost = CompletableDeferred<Unit>()
    val replacement = CompletableDeferred<IGlyphEngine?>()
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val peer = IGlyphEngine.Stub.asInterface(binder)
            if (!ready.complete(peer)) replacement.complete(peer)
        }
        private fun disconnected() {
            ready.complete(null)
            lost.complete(Unit)
        }
        override fun onServiceDisconnected(name: ComponentName) = disconnected()
        override fun onBindingDied(name: ComponentName) {
            replacement.complete(null)
            disconnected()
        }
        override fun onNullBinding(name: ComponentName) = onBindingDied(name)
    }
    val bound = try {
        context.bindService(Intent().setComponent(component), connection, Context.BIND_AUTO_CREATE)
    } catch (_: SecurityException) { false }
    try {
        val remote = if (bound) withTimeoutOrNull(2000) { ready.await() } else null
        val compatible = try {
            remote != null && withContext(Dispatchers.IO) { remote.protocol() } == GlyphContract.VERSION
        } catch (_: RemoteException) { false }
        if (remote == null || !compatible) return@withContext action(VisualOnlyGlyphHardware, false)
        val controller = GlyphController.get(context)
        val sink = RemoteGlyphHardware(BinderLease(remote)) { level ->
            GlyphRuntimeService.generation.value == epoch && GlyphRuntimeService.ready.value && !lost.isCompleted && controller.eligibleForOutput(level)
        }
        coroutineScope {
            val invalid = async { GlyphRuntimeService.generation.first { it != epoch } }
            val work = async { action(sink, true) }
            try {
                select<Unit> {
                    invalid.onAwait { throw IOException("Glyph session invalidated") }
                    lost.onAwait { throw IOException("GlyphEngine disconnected") }
                    work.onAwait { }
                }
            } finally {
                withContext(NonCancellable) {
                    invalid.cancelAndJoin()
                    work.cancelAndJoin()
                    try {
                        withContext(Dispatchers.IO) { sink.clear() }
                    } finally {
                        // Engine cleanup may have run already. Retain this single binding
                        // through one recovery opportunity, even on caller cancellation.
                        if (sink.cleanupUnconfirmed) {
                            val recovered = try {
                                val peer = if (remote.asBinder().isBinderAlive) remote
                                    else withTimeoutOrNull(2000) { replacement.await() }
                                peer != null && context.romSupported() && withContext(Dispatchers.IO) {
                                    peer.protocol() == GlyphContract.VERSION && peer.recoverIdle()
                                }
                            } catch (_: RemoteException) { false }
                            if (!recovered) Log.w("GlyphTransport", "Unable to confirm idle clear")
                        }
                    }
                }
            }
        }
    } finally {
        try { context.unbindService(connection) } catch (_: IllegalArgumentException) { check(!bound) }
    }
}

/** Explicit visual builds can exercise the Torch UI without physical output. */
internal fun Context.glyphTorchPreviewOnly(): Boolean = !resources.getBoolean(R.bool.glyph_rom_enabled)
