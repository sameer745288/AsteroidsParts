package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentOutput
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import java.util.concurrent.atomic.AtomicBoolean

/** One serial IO consumer and one latest pending frame. Clear before relinquishing ownership.
 * Undelivered elements are counted at replacement/cancellation, not inferred from totals.
 */
internal suspend fun holdGlyphFrames(
    hardware: GlyphHardware, frames: Flow<GlyphPersistentOutput>, metrics: GlyphStreamMetrics? = null,
): Unit = withContext(Dispatchers.IO) {
    var failure: Throwable? = null
    val closing = AtomicBoolean(false)
    fun music(output: GlyphPersistentOutput) = output.source == GlyphPersistentSource.MUSIC_VISUALIZATION
    val latest = Channel<GlyphPersistentOutput>(Channel.CONFLATED, onUndeliveredElement = {
        if (music(it)) {
            if (closing.get()) metrics?.cancelled?.incrementAndGet()
            else metrics?.conflated?.incrementAndGet()
        }
    })
    try {
        coroutineScope {
            launch {
                try {
                    frames.collect {
                        if (music(it)) metrics?.offered?.incrementAndGet()
                        latest.send(it)
                    }
                } finally { latest.close() }
            }
            var previous: GlyphPersistentOutput? = null
            var firstMusicWrite = true
            for (output in latest) {
                // Buffered receive may complete without suspension. Never drain a queued
                // frame after cancellation while the preceding Binder write was blocked.
                try { currentCoroutineContext().ensureActive() }
                catch (cancelled: CancellationException) {
                    if (music(output)) metrics?.cancelled?.incrementAndGet()
                    throw cancelled
                }
                val prior = previous
                if (prior != null && prior.brightness == output.brightness && prior.frame.sameChannels(output.frame)) {
                    if (music(output)) metrics?.duplicateWrites?.incrementAndGet()
                    continue
                }
                val began = System.nanoTime()
                try { hardware.render(output.frame, output.brightness) }
                catch (error: Exception) {
                    if (music(output)) metrics?.failedWrites?.incrementAndGet()
                    throw error
                }
                previous = output
                if (music(output)) {
                    metrics?.recordWrite(System.nanoTime() - began)
                    if (firstMusicWrite) { metrics?.sessions?.incrementAndGet(); firstMusicWrite = false }
                }
            }
        }
    } catch (error: Throwable) {
        failure = error
        if (error !is CancellationException) metrics?.transportFailed = true
        throw error
    } finally {
        closing.set(true)
        latest.cancel()
        withContext(NonCancellable) {
            try { hardware.clear() } catch (cleanup: Throwable) {
                val original = failure
                if (original == null) throw cleanup
                if (original !== cleanup) original.addSuppressed(cleanup)
            }
        }
    }
}
