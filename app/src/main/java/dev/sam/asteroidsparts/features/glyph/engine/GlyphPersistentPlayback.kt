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
    trackedSource: GlyphPersistentSource = GlyphPersistentSource.MUSIC_VISUALIZATION,
    nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
): Unit = withContext(Dispatchers.IO) {
    var failure: Throwable? = null
    val closing = AtomicBoolean(false)
    fun tracked(output: GlyphPersistentOutput) = output.source == trackedSource
    val latest = Channel<GlyphPersistentOutput>(Channel.CONFLATED, onUndeliveredElement = {
        if (tracked(it)) {
            if (closing.get()) metrics?.cancelled?.incrementAndGet()
            else metrics?.conflated?.incrementAndGet()
        }
    })
    try {
        coroutineScope {
            launch {
                try {
                    frames.collect {
                        if (tracked(it)) metrics?.offered?.incrementAndGet()
                        latest.send(it)
                    }
                } finally { latest.close() }
            }
            var previous: GlyphPersistentOutput? = null
            var firstTrackedWrite = true
            for (output in latest) {
                // Buffered receive may complete without suspension. Never drain a queued
                // frame after cancellation while the preceding Binder write was blocked.
                try { currentCoroutineContext().ensureActive() }
                catch (cancelled: CancellationException) {
                    if (tracked(output)) metrics?.cancelled?.incrementAndGet()
                    throw cancelled
                }
                // A slow bind/write must never deliver an already expired volume event.
                if (output.expiresAtMs?.let { nowMillis() >= it } == true) continue
                val prior = previous
                if (prior != null && prior.brightness == output.brightness && prior.frame.sameChannels(output.frame)) {
                    if (tracked(output)) metrics?.duplicateWrites?.incrementAndGet()
                    continue
                }
                val began = System.nanoTime()
                try {
                    val job = currentCoroutineContext()
                    val written = hardware.renderIfCurrent(output.frame, output.brightness) {
                        job.ensureActive()
                        output.expiresAtMs?.let { nowMillis() < it } != false
                    }
                    if (!written) continue
                } catch (error: Exception) {
                    if (tracked(output)) metrics?.failedWrites?.incrementAndGet()
                    throw error
                }
                previous = output
                if (tracked(output)) {
                    metrics?.recordWrite(System.nanoTime() - began)
                    if (firstTrackedWrite) { metrics?.sessions?.incrementAndGet(); firstTrackedWrite = false }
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
