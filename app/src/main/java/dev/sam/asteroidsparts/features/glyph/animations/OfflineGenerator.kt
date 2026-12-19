package dev.sam.asteroidsparts.features.glyph.animations

import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisEngine
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.*
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

internal const val MAX_SECONDS = 30
internal enum class GeneratorMode(val title: String, val description: String, val projection: MusicVisualizationMode) {
    BEATS("Beat trigger", "Pulse on each beat", MusicVisualizationMode.BEAT_TRIGGER),
    SMOOTH("Band intensity", "Smooth bass, middle and treble", MusicVisualizationMode.BAND_INTENSITY),
    INVERTED("Inverted band intensity", "Brighten the quieter parts", MusicVisualizationMode.INVERTED_BAND_INTENSITY),
    FREQUENCY("Frequency", "Light up by pitch, from bass to treble", MusicVisualizationMode.BAND_INTENSITY),
    PATTERN("Pattern", "Change the pattern on each beat", MusicVisualizationMode.BAND_INTENSITY)
}

/** Contiguous decoded sample positions are the clock. No dependency on decoder buffer sizes. */
internal class OfflineGenerator(
    val rate: Int,
    private val mode: GeneratorMode,
    private val style: MusicAnimationStyle,
) {
    init { require(rate in 8000..96000) }
    private val frames = mutableListOf<GlyphFrame>()
    private val analysis = AudioAnalysisEngine()
    private val visualizer = MusicVisualizationEngine().also { it.configure(mode.projection, style, 0) }
    private val size = Integer.highestOneBit((rate - 1) / GlyphAnimation.FPS) * 2
    private val samples = DoubleArray(size)
    private val spectrum = WindowSpectrum(size)
    private val waveform = ByteArray(size)
    private var used = 0
    var count = 0
        private set
    val latest get() = analysis.frame

    init {
        waveform.fill(128.toByte())
        analysis.acceptWaveform(waveform, rate.toDouble(), 0)
        analysis.processFft(ByteArray(size), rate.toDouble(), 0)
    }

    fun consume(buffer: ByteBuffer, channels: Int, floating: Boolean) {
        require(channels in 1..2)
        buffer.order(ByteOrder.nativeOrder())
        require(buffer.remaining() % (channels * if (floating) 4 else 2) == 0)
        while (buffer.hasRemaining()) {
            var sum = 0.0
            repeat(channels) {
                val value = if (floating) buffer.float.toDouble() else buffer.short / 32768.0
                require(value.isFinite())
                sum += value.coerceIn(-1.0, 1.0)
            }
            accept(sum / channels)
        }
    }

    fun accept(sample: Double) {
        require(count < rate * MAX_SECONDS) { "Audio exceeds $MAX_SECONDS seconds" }
        samples[used++] = sample
        count++
        if (count == (frames.size + 1) * rate / GlyphAnimation.FPS) emit()
    }

    fun finish(): GlyphAnimation {
        if (used > 0) emit()
        require(frames.isNotEmpty()) { "No decoded audio" }
        return GlyphAnimation(frames)
    }

    private fun emit() {
        val index = frames.size
        val time = index * 1000L / GlyphAnimation.FPS
        // Pad with unsigned silence. FFT coefficients use signed, normalized complex pairs.
        for (i in waveform.indices) waveform[i] = if (i >= used) 128.toByte()
            else (128 + samples[i] * 128).roundToInt().coerceIn(0, 255).toByte()
        analysis.acceptWaveform(waveform, rate.toDouble(), time)
        val audio = analysis.processFft(spectrum.transform(samples, used), rate.toDouble(), time)
        used = 0
        visualizer.offer(audio, time)
        val base = visualizer.render((index + 1) * 1000L / GlyphAnimation.FPS)
        frames += when {
            audio.silent || audio.rmsAmplitude == 0.0 -> GlyphFrame.Off
            mode == GeneratorMode.FREQUENCY -> frequency(audio)
            mode == GeneratorMode.PATTERN -> rotate(base, (audio.beatCount % 3).toInt())
            else -> base
        }
    }

    private fun frequency(audio: AudioAnalysisFrame): GlyphFrame {
        val peaks = DoubleArray(7)
        for (band in 0 until 15) {
            val group = band * 7 / 15
            peaks[group] = max(peaks[group], audio.bandLevel(band))
        }
        return GlyphFrame.of(IntArray(36) { channel ->
            val group = GlyphGeneratedPatterns.audioBandForChannel(channel) * 7 / 15
            val first = (0..channel).first { GlyphGeneratedPatterns.audioBandForChannel(it) * 7 / 15 == group }
            val length = (0..35).count { GlyphGeneratedPatterns.audioBandForChannel(it) * 7 / 15 == group }
            val level = if (style == MusicAnimationStyle.BRIGHTNESS_PULSE) peaks[group]
                else (peaks[group] * length - (channel - first)).coerceIn(0.0, 1.0)
            (level * 4095).roundToInt()
        })
    }

    private fun rotate(frame: GlyphFrame, shift: Int): GlyphFrame {
        val values = frame.copyChannels()
        val strips = GlyphStrip.entries
        val output = IntArray(36)
        for ((index, strip) in strips.withIndex()) {
            val source = strips[(index + shift) % 3].channels
            for ((i, channel) in strip.channels.withIndex()) {
                output[channel] = values[source.first + i * source.count() / strip.channels.count()]
            }
        }
        return GlyphFrame.of(output)
    }
}

/** In-place radix-2 FFT of a Hann window, normalized for its coherent gain. */
private class WindowSpectrum(private val n: Int) {
    private val real = DoubleArray(n)
    private val imaginary = DoubleArray(n)
    private val cosines = DoubleArray(n) { cos(2 * PI * it / n) }
    private val sines = DoubleArray(n) { -sin(2 * PI * it / n) }
    private val packed = ByteArray(n)
    private val reversed = IntArray(n) { Integer.reverse(it) ushr (32 - Integer.numberOfTrailingZeros(n)) }

    fun transform(samples: DoubleArray, used: Int): ByteArray {
        imaginary.fill(0.0)
        for (i in real.indices) {
            real[reversed[i]] = if (i < used) samples[i] * (1 - cos(2 * PI * (i + 0.5) / used)) else 0.0
        }
        var half = 1
        while (half < n) {
            for (start in 0 until n step (2 * half)) {
                for (j in 0 until half) {
                    val a = start + j
                    val b = a + half
                    val k = j * (n / (2 * half))
                    val r = real[b] * cosines[k] - imaginary[b] * sines[k]
                    val im = real[b] * sines[k] + imaginary[b] * cosines[k]
                    real[b] = real[a] - r
                    imaginary[b] = imaginary[a] - im
                    real[a] += r
                    imaginary[a] += im
                }
            }
            half *= 2
        }
        fun quantize(value: Double) = (128 * value / used).roundToInt().coerceIn(-128, 127).toByte()
        packed[0] = quantize(real[0])
        packed[1] = quantize(real[n / 2])
        for (i in 1 until n / 2) {
            packed[2 * i] = quantize(real[i])
            packed[2 * i + 1] = quantize(imaginary[i])
        }
        return packed
    }
}
