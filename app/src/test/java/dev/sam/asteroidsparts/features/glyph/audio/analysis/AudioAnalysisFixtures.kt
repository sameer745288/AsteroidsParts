package dev.sam.asteroidsparts.features.glyph.audio.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Ideal bin-centered tone plus independently quantized unsigned PCM. No framework stubs. */
internal object AudioAnalysisFixtures {
    fun waveform(size: Int = 512, bin: Int = 2, amplitude: Double = 0.5): ByteArray =
        ByteArray(size) { (128 + 128 * amplitude * cos(2 * PI * bin * it / size)).roundToInt().coerceIn(0, 255).toByte() }

    fun fft(size: Int = 512, bin: Int = 2, amplitude: Double = 0.5): ByteArray = ByteArray(size).apply {
        val coefficient = (amplitude * if (bin == 0 || bin == size / 2) 128 else 64).roundToInt().coerceIn(-128, 127).toByte()
        this[when (bin) { 0 -> 0; size / 2 -> 1; else -> 2 * bin }] = coefficient
    }

    /** Small test-only DFT independently derives the packed representation from PCM. */
    fun dft(waveform: ByteArray): ByteArray = ByteArray(waveform.size).apply {
        for (bin in 0..waveform.size / 2) {
            var real = 0.0; var imaginary = 0.0
            waveform.forEachIndexed { index, sample ->
                val value = ((sample.toInt() and 255) - 128) / 128.0
                val angle = 2 * PI * bin * index / waveform.size
                real += value * cos(angle); imaginary -= value * sin(angle)
            }
            fun pack(value: Double) = (value * 128 / waveform.size).roundToInt().coerceIn(-128, 127).toByte()
            when (bin) {
                0 -> this[0] = pack(real)
                waveform.size / 2 -> this[1] = pack(real)
                else -> { this[2 * bin] = pack(real); this[2 * bin + 1] = pack(imaginary) }
            }
        }
    }

    fun process(engine: AudioAnalysisEngine, time: Long, amplitude: Double = 0.5,
        bin: Int = 2, size: Int = 512, rate: Double = 48000.0): AudioAnalysisFrame {
        engine.acceptWaveform(waveform(size, bin, amplitude), rate, time)
        return engine.processFft(fft(size, bin, amplitude), rate, time)
    }
}
