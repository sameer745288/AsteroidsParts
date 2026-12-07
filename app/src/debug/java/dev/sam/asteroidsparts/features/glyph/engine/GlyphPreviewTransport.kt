package dev.sam.asteroidsparts.features.glyph.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.nothing.thirdparty.IGlyphService
import dev.sam.asteroidsparts.debug.GlyphAdapterHardware
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Debug-only bridge. Keep the binding until engine cleanup has completed. */
internal suspend fun withGlyphPreviewHardware(
    context: Context,
    action: suspend (GlyphHardware, Boolean) -> Unit,
) = withContext(Dispatchers.Main.immediate) {
    val ready = CompletableDeferred<IGlyphService?>()
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            ready.complete(IGlyphService.Stub.asInterface(binder))
        }
        override fun onServiceDisconnected(name: ComponentName) { ready.complete(null) }
        override fun onNullBinding(name: ComponentName) { ready.complete(null) }
        override fun onBindingDied(name: ComponentName) { ready.complete(null) }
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
        else action(GlyphAdapterHardware(service, context.packageName), true)
    } finally {
        if (bound) context.unbindService(connection)
    }
}
