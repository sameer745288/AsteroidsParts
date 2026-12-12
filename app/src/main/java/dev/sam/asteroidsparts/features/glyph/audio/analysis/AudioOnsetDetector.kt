package dev.sam.asteroidsparts.features.glyph.audio.analysis

import kotlin.math.abs
import kotlin.math.sqrt

/** Adaptive onset events, not tempo estimation. Uses pre-gain positive spectral flux
 * plus bass rise, a learned flux baseline/deviation, hysteresis and a refractory interval.
 * Constant tones cannot retrigger merely because time has elapsed or gain is increasing.
 */
internal class AudioOnsetDetector(private val config: AudioAnalysisConfig) {
    private val previous = DoubleArray(VisualizerFftAnalyzer.BAND_COUNT)
    private val bassBaseline = AudioTimeSmoother(800.0, 800.0)
    private val fluxBaseline = AudioTimeSmoother(config.onsetBaselineMs, config.onsetBaselineMs)
    private val fluxDeviation = AudioTimeSmoother(config.onsetBaselineMs, config.onsetBaselineMs)
    private var primed = false
    private var armed = true
    private var previousBass = 0.0
    private var previousConfirmedRms = 0.0
    var lastBeatTimeMs: Long? = null
        private set

    fun update(spectrum: VisualizerFftAnalyzer, silent: Boolean, nowMs: Long, waveformRms: Double): Boolean {
        var positiveChange = 0.0
        var currentTotal = 0.0
        for (band in previous.indices) {
            val amplitude = if (silent) 0.0 else sqrt(spectrum.bandEnergy(band))
            positiveChange += (amplitude - previous[band]).coerceAtLeast(0.0)
            currentTotal += amplitude
            previous[band] = amplitude
        }
        val flux = (positiveChange / maxOf(currentTotal, 0.01)).coerceIn(0.0, 1.0)
        val bass = if (silent) 0.0 else sqrt(spectrum.bassEnergy)
        val bassRise = bass > maxOf(0.02, previousBass * 1.35) && bass > bassBaseline.value * 1.3
        // Flux is bounded by one. Preserve headroom for strong real onsets even in dense music.
        val threshold = maxOf(config.onsetFluxFloor, minOf(0.85, fluxBaseline.value + 2.0 * fluxDeviation.value))
        val elapsed = lastBeatTimeMs?.let { nowMs - it } ?: Long.MAX_VALUE
        // At near-quantization levels, FFT coefficient phase/rounding can cause large
        // relative flux on a steady tone. Require a real waveform rise there as well.
        val quietRise = waveformRms >= config.silenceOpenAmplitude || waveformRms > previousConfirmedRms * 1.2
        val beat = primed && !silent && armed && elapsed >= config.minimumBeatIntervalMs &&
            quietRise && flux > threshold && (bassRise || flux > 0.25)
        if (beat) { lastBeatTimeMs = nowMs; armed = false }
        if (silent || flux < config.onsetFluxFloor * 0.5) armed = true
        previousBass = bass
        if (!silent || waveformRms <= config.noiseFloor) previousConfirmedRms = if (silent) 0.0 else waveformRms
        bassBaseline.update(bass, nowMs)
        // Update statistics after admission so a transient cannot erase its own novelty.
        val baseline = fluxBaseline.value
        fluxBaseline.update(if (primed) flux else 0.0, nowMs)
        fluxDeviation.update(if (primed) abs(flux - baseline) else 0.0, nowMs)
        primed = true
        return beat
    }

    fun reset() {
        previous.fill(0.0); bassBaseline.reset(); fluxBaseline.reset(); fluxDeviation.reset()
        primed = false; armed = true; previousBass = 0.0; previousConfirmedRms = 0.0; lastBeatTimeMs = null
    }
}
