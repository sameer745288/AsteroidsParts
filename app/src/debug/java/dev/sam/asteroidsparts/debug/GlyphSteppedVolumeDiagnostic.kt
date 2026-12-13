package dev.sam.asteroidsparts.debug

import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.volume.MediaVolumeReading
import dev.sam.asteroidsparts.features.glyph.volume.VolumeIndicatorStyle
import kotlinx.coroutines.*
import java.util.Locale

/** A synthetic reading of each NATIVE index, using the unchanged live volume generator.
 * No system volume writes or audio capture. Range comes from AudioManager at explicit Start.
 */
internal data class GlyphVolumeStep(val reading: MediaVolumeReading, val frame: GlyphFrame,
    val style: VolumeIndicatorStyle = VolumeIndicatorStyle.FRACTIONAL_FILL) {
    /** The supplied raw/scaled arrays are those just delivered by GlyphAdapterHardware,
     * not independently recomputed transport predictions. Completion is not driver ACK.
     */
    fun report(raw: GlyphFrame, binder: IntArray): String {
        val channels = raw.copyChannels()
        val right = GlyphStrip.RIGHT.channels
        val fraction = checkNotNull(reading.fraction)
        val expectedLength = if (reading.muted) 0.0 else
            (reading.current.toLong() - reading.minimum).toDouble() /
                (reading.maximum.toLong() - reading.minimum) * right.count()
        return String.format(Locale.ROOT,
            "index=%d min=%d max=%d style=%s fraction=%.6f expectedLength=%.6f full=%d boundaryRaw=%d " +
                "rawRight=%s binderRight=%s otherRawZero=%s otherBinderZero=%s; Binder completion, not driver ACK",
            reading.current, reading.minimum, reading.maximum, style.name, fraction,
            expectedLength, right.count { channels[it] == 4095 },
            right.firstOrNull { channels[it] in 1..4094 }?.let { channels[it] } ?: 0,
            right.map { channels[it] }, right.map { binder[it] },
            channels.indices.filter { it !in right }.all { channels[it] == 0 },
            binder.indices.filter { it !in right }.all { binder[it] == 0 })
    }
}

internal object GlyphSteppedVolumeDiagnostic {
    /** Bounded opt-in diagnostic; unusual larger ranges are reported as unsupported. */
    fun steps(minimum: Int, maximum: Int, descending: Boolean = false,
        style: VolumeIndicatorStyle = VolumeIndicatorStyle.FRACTIONAL_FILL): List<GlyphVolumeStep> {
        require(minimum >= 0 && maximum.toLong() - minimum in 1L..127L) { "Unsupported diagnostic range" }
        val indices = if (descending) (minimum..maximum).reversed() else minimum..maximum
        return indices.map { index ->
            val reading = MediaVolumeReading(index, minimum, maximum)
            GlyphVolumeStep(reading, reading.frame(style), style)
        }
    }

    /** At 0–15: 16 steps × 1500 ms = 24 seconds. Larger supported ranges stay <=30 s.
     * Caller reserves shared temporary playback first; calls/policy/Stop still cancel it.
     */
    suspend fun play(hardware: GlyphHardware, brightness: Int, steps: List<GlyphVolumeStep>,
        stepMs: Long = minOf(1500L, 30000L / steps.size.coerceAtLeast(1)),
        onStep: (GlyphVolumeStep) -> Unit = {}): Unit = withContext(Dispatchers.IO) {
        require(steps.size in 2..128 && stepMs in 0..1500 && stepMs * steps.size <= 30000)
        var failure: Throwable? = null
        try {
            for (step in steps) {
                currentCoroutineContext().ensureActive()
                onStep(step)
                hardware.render(step.frame, brightness)
                delay(stepMs)
            }
        } catch (error: Throwable) {
            failure = error
            throw error
        } finally {
            withContext(NonCancellable) {
                try { hardware.clear() } catch (cleanup: Throwable) {
                    val original = failure
                    if (original == null) throw cleanup
                    if (original !== cleanup) original.addSuppressed(cleanup)
                }
            }
        }
    }
}
