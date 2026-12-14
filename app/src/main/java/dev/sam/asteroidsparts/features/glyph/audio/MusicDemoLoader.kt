package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationDemo
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class MusicDemoKey(val mode: MusicVisualizationMode, val style: MusicAnimationStyle)
internal data class MusicDemoResult(val key: MusicDemoKey, val animation: GlyphAnimation)

/** Screen-owned, main-confined request lifecycle. At most one completed animation is
 * cached, and repeated requests share the active generation. Stop/hidden/config changes
 * cancel generation; a late result cannot replace the current request or enter the cache.
 */
internal class MusicDemoLoader(
    private val scope: CoroutineScope,
    private val generate: suspend (MusicDemoKey) -> GlyphAnimation = { key ->
        withContext(Dispatchers.Default) {
            val context = currentCoroutineContext()
            MusicVisualizationDemo.create(key.mode, key.style) { context.ensureActive() }
        }
    },
    private val onFailure: (Exception) -> Unit = {},
) : AutoCloseable {
    private val mutable = MutableStateFlow<MusicDemoResult?>(null)
    val state = mutable.asStateFlow()
    private var requested: MusicDemoKey? = null
    private var cached: MusicDemoResult? = null
    private var job: Job? = null
    private var generation = 0L
    private var closed = false

    fun request(key: MusicDemoKey?) {
        if (closed || requested == key) return
        requested = key
        val token = ++generation
        job?.cancel()
        job = null
        mutable.value = null
        if (key == null) return
        if (cached?.key == key) {
            mutable.value = cached
            return
        }
        job = scope.launch {
            try {
                val animation = generate(key)
                currentCoroutineContext().ensureActive()
                if (!closed && generation == token && requested == key) {
                    val result = MusicDemoResult(key, animation)
                    cached = result
                    mutable.value = result
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!closed && generation == token) {
                    requested = null
                    onFailure(error)
                }
            }
        }
    }

    override fun close() {
        if (closed) return
        request(null)
        closed = true
        cached = null
    }
}
