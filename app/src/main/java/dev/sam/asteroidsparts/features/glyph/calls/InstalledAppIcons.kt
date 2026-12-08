package dev.sam.asteroidsparts.features.glyph.calls

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Process-wide, bounded bitmap cache shared by all app selector windows. */
internal object InstalledAppIcons {
    data class Key(val packageName: String, val sizePx: Int, val densityDpi: Int, val uiMode: Int)
    private data class Entry(val bitmap: ImageBitmap, val loadedAt: Long)
    private const val TTL_MS = 300_000L
    private val cache = object : LruCache<Key, Entry>(8 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Entry): Int = value.bitmap.width * value.bitmap.height * 4
    }
    private val loaders = Semaphore(3)

    fun cached(key: Key): ImageBitmap? = cache.get(key)?.takeIf {
        SystemClock.elapsedRealtime() - it.loadedAt < TTL_MS
    }?.bitmap

    suspend fun load(context: Context, key: Key): ImageBitmap? {
        cached(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            loaders.withPermit {
                cached(key) ?: try {
                    context.packageManager.getApplicationIcon(key.packageName)
                        .toBitmap(width = key.sizePx, height = key.sizePx)
                        .asImageBitmap().also {
                            cache.put(key, Entry(it, SystemClock.elapsedRealtime()))
                        }
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                } catch (_: RuntimeException) {
                    null
                }
            }
        }
    }
}
