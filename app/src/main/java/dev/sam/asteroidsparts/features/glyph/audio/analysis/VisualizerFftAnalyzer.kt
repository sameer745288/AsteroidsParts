package dev.sam.asteroidsparts.features.glyph.audio.analysis

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/** Android-free interpretation of Visualizer's packed, signed 8-bit real FFT.
 * Frequency bands keep fixed musical boundaries across sample rates. Empty bands stay zero:
 * a short capture cannot resolve frequencies below its first non-DC bin.
 * Powers are relative squared FFT coefficients, not calibrated acoustic measurements.
 */
internal class VisualizerFftAnalyzer {
    private val edges = DoubleArray(BAND_COUNT + 1) { 20.0 * 1000.0.pow(it.toDouble() / BAND_COUNT) }
    private val powers = DoubleArray(BAND_COUNT)
    private var binBands = IntArray(0)
    private var binRegions = IntArray(0)
    var captureSize = 0
        private set
    var samplingRateHz = 0.0
        private set
    var bassEnergy = 0.0
        private set
    var midrangeEnergy = 0.0
        private set
    var trebleEnergy = 0.0
        private set
    var dcMagnitude = 0.0
        private set
    var nyquistMagnitude = 0.0
        private set

    fun bandLowerHz(index: Int): Double = edges[index.also { require(it in 0 until BAND_COUNT) }]
    fun bandUpperHz(index: Int): Double = edges[index.also { require(it in 0 until BAND_COUNT) } + 1]
    fun bandEnergy(index: Int): Double = powers[index]

    fun binFrequencyHz(bin: Int): Double {
        require(captureSize > 0 && bin in 0..captureSize / 2)
        return bin * samplingRateHz / captureSize
    }

    fun bandAtFrequency(frequencyHz: Double): Int {
        if (!frequencyHz.isFinite() || frequencyHz < edges.first() || frequencyHz > edges.last()) return -1
        for (band in 0 until BAND_COUNT - 1) if (frequencyHz < edges[band + 1]) return band
        return BAND_COUNT - 1 // Include the final upper boundary.
    }

    fun analyze(fft: ByteArray, sampleRateHz: Double): Boolean {
        clearEnergies()
        if (!validFormat(fft.size, sampleRateHz)) return false
        if (captureSize != fft.size || samplingRateHz != sampleRateHz) {
            captureSize = fft.size
            samplingRateHz = sampleRateHz
            binBands = IntArray(captureSize / 2 + 1) { bandAtFrequency(binFrequencyHz(it)) }
            binRegions = IntArray(binBands.size) { bin ->
                val frequency = binFrequencyHz(bin)
                when {
                    binBands[bin] < 0 -> 0
                    frequency < 250 -> 1
                    frequency < 4000 -> 2
                    else -> 3
                }
            }
        }
        dcMagnitude = abs(fft[0].toInt()) / 128.0
        nyquistMagnitude = abs(fft[1].toInt()) / 128.0
        // DC is decoded but excluded from musical bands and onset detection.
        for (bin in 1..captureSize / 2) {
            val band = binBands[bin]
            if (band < 0) continue
            val magnitude = if (bin == captureSize / 2) nyquistMagnitude
                else hypot(fft[2 * bin].toDouble(), fft[2 * bin + 1].toDouble()) / 128.0
            // Interior bins have a conjugate partner; DC and Nyquist are single real bins.
            val power = magnitude * magnitude * if (bin == captureSize / 2) 1.0 else 2.0
            powers[band] += power
            when (binRegions[bin]) {
                1 -> bassEnergy += power
                2 -> midrangeEnergy += power
                3 -> trebleEnergy += power
            }
        }
        return true
    }

    fun reset() {
        clearEnergies()
        // Keep only reusable frequency lookup tables, never callback buffers.
    }

    private fun clearEnergies() {
        powers.fill(0.0)
        bassEnergy = 0.0; midrangeEnergy = 0.0; trebleEnergy = 0.0
        dcMagnitude = 0.0; nyquistMagnitude = 0.0
    }

    companion object {
        const val BAND_COUNT = 15
        const val MAX_CAPTURE_SIZE = 4096

        fun validFormat(size: Int, sampleRateHz: Double): Boolean =
            size in 2..MAX_CAPTURE_SIZE && size and (size - 1) == 0 &&
                sampleRateHz.isFinite() && sampleRateHz in 1000.0..384000.0

        /** Waveform samples are unsigned and centered on 128, unlike FFT coefficients. */
        fun waveformRms(samples: ByteArray): Double {
            require(samples.isNotEmpty())
            var power = 0.0
            for (sample in samples) {
                val value = ((sample.toInt() and 255) - 128) / 128.0
                power += value * value
            }
            return kotlin.math.sqrt(power / samples.size)
        }
    }
}
