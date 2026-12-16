package dev.sam.asteroidsparts.features.glyph.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.nothing.thirdparty.IGlyphService
import dev.sam.asteroidsparts.debug.GlyphAdapterHardware
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Debug-only bridge. Keep the binding until engine cleanup has completed. */
internal suspend fun withGlyphPreviewHardware(
    context: Context,
    action: suspend (GlyphHardware, Boolean) -> Unit,
) = withGlyphPreviewHardware(context, null, action)

internal suspend fun withGlyphPreviewHardware(
    context: Context,
    streamMetrics: GlyphStreamMetrics?,
    action: suspend (GlyphHardware, Boolean) -> Unit,
) = withContext(Dispatchers.Main.immediate) {
    if (!dev.sam.asteroidsparts.BuildConfig.LEGACY_GLYPH_BRIDGE) {
        return@withContext action(VisualOnlyGlyphHardware, false)
    }
    val ready = CompletableDeferred<IGlyphService?>()
    val lost = CompletableDeferred<Unit>()
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            ready.complete(IGlyphService.Stub.asInterface(binder))
        }
        override fun onServiceDisconnected(name: ComponentName) { ready.complete(null); lost.complete(Unit) }
        override fun onNullBinding(name: ComponentName) { ready.complete(null); lost.complete(Unit) }
        override fun onBindingDied(name: ComponentName) { ready.complete(null); lost.complete(Unit) }
    }
    var bound = false
    try {
        bound = try {
            context.bindService(Intent("com.nothing.thirdparty.IGlyphService").apply {
                component = ComponentName("com.nothing.thirdparty", "com.nothing.thirdparty.GlyphService")
            }, connection, Context.BIND_AUTO_CREATE)
        } catch (_: SecurityException) { false }
        val service = if (bound) withTimeoutOrNull(2000) { ready.await() } else null
        if (service == null) action(VisualOnlyGlyphHardware, false)
        else coroutineScope {
            val playback = async { action(GlyphAdapterHardware(service, context.packageName, streamMetrics), true) }
            try {
                select<Unit> {
                    lost.onAwait { throw IOException("GlyphAdapter connection lost") }
                    playback.onAwait { }
                }
            } finally {
                withContext(NonCancellable) { playback.cancelAndJoin() }
            }
        }
    } finally {
        if (bound) context.unbindService(connection)
    }
}

/** Explicit visual builds can exercise the Torch UI without physical output. */
internal fun Context.glyphTorchPreviewOnly(): Boolean = !dev.sam.asteroidsparts.BuildConfig.LEGACY_GLYPH_BRIDGE
