package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One playback owner per physical transport. Callers cancel and join before replacing a preview. */
internal class GlyphPlaybackEngine(
    private val hardware: GlyphHardware,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowNanos: () -> Long = System::nanoTime,
    private val waitNanos: suspend (Long) -> Unit = { nanos ->
        if (nanos > 0) delay((nanos + 999_999L) / 1_000_000L)
    },
) {
    private val mutex = Mutex()

    /** Absolute 60 Hz timeline; skip expired frames rather than queue or accumulate drift. */
    suspend fun play(
        animation: GlyphAnimation,
        brightnessLevel: Int,
        repeatCount: Int = 1,
        reverse: Boolean = false,
        onFrame: (GlyphFrame) -> Unit = {},
    ) {
        Phone3aGlyphProfile.driverBrightness(brightnessLevel)
        require(repeatCount in 1..10)
        val totalFrames = animation.frameCount.toLong() * repeatCount
        withContext(dispatcher) {
            mutex.withLock {
                var primaryFailure: Throwable? = null
                try {
                    val start = nowNanos()
                    var next = 0L
                    while (next < totalFrames) {
                        currentCoroutineContext().ensureActive()
                        val elapsed = (nowNanos() - start).coerceAtLeast(0L)
                        val due = (elapsed / NANOS_PER_SECOND) * GlyphAnimation.FPS +
                            (elapsed % NANOS_PER_SECOND) * GlyphAnimation.FPS / NANOS_PER_SECOND
                        if (due >= totalFrames) break
                        if (due < next) {
                            waitNanos(deadline(next) - elapsed)
                            continue
                        }
                        val index = (due % animation.frameCount).toInt()
                        val frame = animation[if (reverse) animation.frameCount - 1 - index else index]
                        hardware.render(frame, brightnessLevel)
                        onFrame(frame)
                        next = due + 1
                    }
                    // Keep the final frame visible for its remaining scheduled interval.
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val remaining = deadline(totalFrames) - (nowNanos() - start)
                        if (remaining <= 0) break
                        waitNanos(remaining)
                    }
                } catch (failure: Throwable) {
                    primaryFailure = failure
                    throw failure
                } finally {
                    // Blocking writes stay off the UI thread; cancellation cannot bypass cleanup.
                    withContext(NonCancellable) {
                        try { hardware.clear() } catch (cleanup: Throwable) {
                            val original = primaryFailure
                            if (original == null) throw cleanup
                            if (original !== cleanup) original.addSuppressed(cleanup)
                        }
                    }
                }
            }
        }
    }

    private fun deadline(frame: Long): Long =
        (frame * NANOS_PER_SECOND + GlyphAnimation.FPS - 1) / GlyphAnimation.FPS

    private companion object { const val NANOS_PER_SECOND = 1_000_000_000L }
}
