package dev.sam.asteroidsparts.features.glyph.audio.analysis

import kotlin.math.sqrt

/** An immutable processed frame. Only a fresh 15-value result array escapes the engine;
 * raw waveform/FFT buffers are borrowed synchronously and never retained.
 */
internal class AudioAnalysisFrame(
    private val levels: DoubleArray,
    val rmsAmplitude: Double,
    val normalizedAmplitude: Double,
    val smoothedIntensity: Double,
    val bassEnergy: Double,
    val midrangeEnergy: Double,
    val trebleEnergy: Double,
    val normalizationGain: Double,
    val silent: Boolean,
    val clipped: Boolean,
    val validInput: Boolean,
    val beatDetected: Boolean,
    val beatCount: Long,
    val lastBeatTimeMs: Long?,
    val dominantBandIndex: Int = -1,
    val dominantBandEnergy: Double = 0.0,
    val waveformTimestampMs: Long? = null,
    val fftTimestampMs: Long? = null,
) {
    fun bandLevel(index: Int): Double = levels[index]
    val deliverySkewMs: Long? get() = waveformTimestampMs?.let { waveform -> fftTimestampMs?.minus(waveform) }

    companion object {
        fun empty(validInput: Boolean = false, beatCount: Long = 0, gain: Double = 1.0,
            waveformTimestampMs: Long? = null, fftTimestampMs: Long? = null) =
            AudioAnalysisFrame(DoubleArray(15), 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                gain, true, false, validInput, false, beatCount, null,
                waveformTimestampMs = waveformTimestampMs, fftTimestampMs = fftTimestampMs)
    }
}

/** Single-owner pure Kotlin processing. Times are caller-provided monotonic milliseconds;
 * sampling frequency is Hz, not Visualizer's milliHertz. No Android classes or I/O.
 * A format change, backward timestamp, stale waveform or long gap resets learned state.
 */
internal class AudioAnalysisEngine(private val config: AudioAnalysisConfig = AudioAnalysisConfig()) {
    private val spectrum = VisualizerFftAnalyzer()
    private val normalizer = AudioAmplitudeNormalizer(config)
    private val intensity = AudioTimeSmoother(config.attackMs, config.releaseMs)
    private val bands = Array(15) { AudioTimeSmoother(config.attackMs, config.releaseMs) }
    private val onset = AudioOnsetDetector(config)
    private var waveformAt: Long? = null
    private var fftAt: Long? = null
    private var waveformSize = 0
    private var waveformRate = 0.0
    private var waveformConsumed = false
    private var quietSpectrumSinceMs: Long? = null
    private var rms = 0.0
    private var clipped = false
    private var beats = 0L
    var frame = AudioAnalysisFrame.empty()
        private set
    val waveformRms: Double get() = rms

    fun acceptWaveform(samples: ByteArray, samplingRateHz: Double, nowMs: Long): Boolean {
        if (!VisualizerFftAnalyzer.validFormat(samples.size, samplingRateHz) || nowMs < 0 ||
            waveformAt?.let { nowMs < it } == true) {
            reset(); return false
        }
        if (waveformAt?.let { nowMs - it > config.resetGapMs } == true ||
            waveformSize != 0 && (waveformSize != samples.size || waveformRate != samplingRateHz)) reset()
        waveformAt = nowMs; waveformSize = samples.size; waveformRate = samplingRateHz
        waveformConsumed = false
        rms = VisualizerFftAnalyzer.waveformRms(samples)
        var clippedSamples = 0
        for (sample in samples) {
            val unsigned = sample.toInt() and 255
            if (unsigned == 0 || unsigned == 255) clippedSamples++
        }
        clipped = clippedSamples.toDouble() / samples.size >= 0.01
        return true
    }

    fun processFft(fft: ByteArray, samplingRateHz: Double, nowMs: Long): AudioAnalysisFrame {
        val waveformTime = waveformAt
        if (nowMs < 0 || waveformTime?.let { nowMs < it } == true ||
            fftAt?.let { nowMs < it || nowMs - it > config.resetGapMs } == true ||
            !VisualizerFftAnalyzer.validFormat(fft.size, samplingRateHz) ||
            waveformTime != null && (waveformSize != fft.size || waveformRate != samplingRateHz)) {
            reset(); return frame
        }
        if (waveformTime == null || waveformConsumed || nowMs - waveformTime > config.maximumWaveformAgeMs) {
            // Never reuse one waveform for multiple FFTs. A dropped/reordered callback must
            // not invent a beat or erase learned gain/beat totals. Report the rejected pair.
            quietSpectrumSinceMs = null
            waveformConsumed = true
            frame = AudioAnalysisFrame.empty(beatCount = beats, gain = normalizer.gain,
                waveformTimestampMs = waveformTime, fftTimestampMs = nowMs)
            return frame
        }
        waveformConsumed = true
        spectrum.analyze(fft, samplingRateHz)
        fftAt = nowMs
        var dominantBand = -1
        var dominantPower = 0.0
        for (band in 0 until 15) if (spectrum.bandEnergy(band) > dominantPower) {
            dominantPower = spectrum.bandEnergy(band); dominantBand = band
        }
        val totalPower = spectrum.bassEnergy + spectrum.midrangeEnergy + spectrum.trebleEnergy
        val coherentQuiet = rms >= config.quietSignalAmplitude &&
            totalPower >= config.quietSpectrumMinimumPower && totalPower <= 4 * rms * rms &&
            dominantPower >= totalPower * config.quietSpectrumConcentration
        val quietSince = if (coherentQuiet) quietSpectrumSinceMs ?: nowMs.also { quietSpectrumSinceMs = it }
            else null.also { quietSpectrumSinceMs = null }
        val confirmedQuiet = quietSince != null && nowMs - quietSince >= config.quietSpectrumConfirmationMs
        normalizer.update(rms, nowMs, confirmedQuiet)
        val smoothed = intensity.update(normalizer.amplitude, nowMs).coerceIn(0.0, 1.0)
        val levels = DoubleArray(15) { band ->
            val target = if (!normalizer.signalPresent) 0.0 else
                ((sqrt(spectrum.bandEnergy(band)) - config.noiseFloor).coerceAtLeast(0.0) * normalizer.gain).coerceIn(0.0, 1.0)
            bands[band].update(target, nowMs).coerceIn(0.0, 1.0)
        }
        val beat = onset.update(spectrum, !normalizer.signalPresent, nowMs, rms)
        if (beat) beats++
        frame = AudioAnalysisFrame(levels, rms, normalizer.amplitude, smoothed,
            spectrum.bassEnergy, spectrum.midrangeEnergy, spectrum.trebleEnergy,
            normalizer.gain, normalizer.silent, clipped, true, beat, beats, onset.lastBeatTimeMs,
            dominantBand, dominantPower, waveformTime, nowMs)
        return frame
    }

    fun reset() {
        spectrum.reset(); normalizer.reset(); intensity.reset(); bands.forEach { it.reset() }; onset.reset()
        waveformAt = null; fftAt = null; waveformSize = 0; waveformRate = 0.0
        waveformConsumed = false; quietSpectrumSinceMs = null
        rms = 0.0; clipped = false; beats = 0
        frame = AudioAnalysisFrame.empty()
    }
}
