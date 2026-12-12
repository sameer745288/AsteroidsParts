package dev.sam.asteroidsparts.debug

import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class GlyphFillStep(val strip: GlyphStrip, val percent: Int, val frame: GlyphFrame)

/** Audio-independent, debug-only fixture. Linear coverage makes the requested percentages
 * unambiguous. Always 36 values, zeros outside the chosen strip/prefix, one fractional LED.
 */
internal object GlyphSteppedFillDiagnostic {
    fun steps(): List<GlyphFillStep> = GlyphStrip.entries.flatMap { strip ->
        listOf(0, 25, 50, 75, 100).map { percent ->
            GlyphFillStep(strip, percent, GlyphGeneratedPatterns.level(strip, percent / 100f))
        }
    }

    /** Caller reserves the EXISTING controller first. Exactly 15 data writes, no 60 Hz
     * duplicate animation writes, one transport session. Stop/preemption clears before return.
     */
    suspend fun play(hardware: GlyphHardware, brightness: Int, stepMs: Long = 1000,
        onStep: (GlyphFillStep) -> Unit = {}): Unit = withContext(Dispatchers.IO) {
        require(stepMs in 0..2000)
        var failure: Throwable? = null
        try {
            for (step in steps()) {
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
