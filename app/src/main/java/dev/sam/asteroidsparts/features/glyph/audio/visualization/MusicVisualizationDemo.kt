package dev.sam.asteroidsparts.features.glyph.audio.visualization

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import kotlin.math.sin

/** Explicitly simulated fallback only. Synthetic processed inputs feed the SAME renderer
 * as live output. No capture, real-audio beat detector, hardware or brightness scale here.
 */
internal object MusicVisualizationDemo {
    const val FRAME_COUNT = 504 // Preserve the existing 8.4-second demo duration.
    fun create(mode: MusicVisualizationMode, style: MusicAnimationStyle,
        checkCancellation: () -> Unit = {},
    ): GlyphAnimation {
        val engine = MusicVisualizationEngine().apply { configure(mode, style, 0) }
        var nextAnalysisAt = 0L
        return GlyphAnimation(List(FRAME_COUNT) { index ->
            checkCancellation()
            val now = index * 1000L / GlyphAnimation.FPS
            if (now >= nextAnalysisAt) {
                engine.offer(sample(now), now)
                nextAnalysisAt += 50
            }
            engine.render(now)
        })
    }

    /** Original sine/envelope family, now simulated spectral data rather than LED amplitudes.
     * Periodic events are confined to this labelled demo; live frames use real analysis events.
     */
    fun sample(nowMs: Long): AudioAnalysisFrame {
        require(nowMs >= 0)
        val sample = nowMs / 70.0
        val bands = DoubleArray(15) { band ->
            val wave = 0.5 + 0.5 * sin(sample * 0.31 + band * 0.53)
            val envelope = 0.5 + 0.5 * sin(sample * 0.17 + band * 0.98)
            wave * envelope
        }
        fun power(range: IntRange) = range.sumOf { bands[it] * bands[it] }
        val amplitude = 0.5 + 0.25 * sin(nowMs / 800.0)
        val beatAt = nowMs / 500 * 500
        return AudioAnalysisFrame(bands, amplitude / 2, amplitude, amplitude,
            power(0..4), power(5..10), power(11..14), 1.0, false, false, true,
            nowMs == beatAt, nowMs / 500 + 1, beatAt,
            waveformTimestampMs = nowMs, fftTimestampMs = nowMs)
    }
}
