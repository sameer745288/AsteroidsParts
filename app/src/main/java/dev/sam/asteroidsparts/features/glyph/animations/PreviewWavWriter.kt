package dev.sam.asteroidsparts.features.glyph.animations

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Only one result per model is retained. Remove orphaned preview files on the
 * first generation in this process (the app has no secondary process). */
internal object PreviewAudioCache {
    private var prepared = false
    @Synchronized fun prepare(cache: File) {
        if (prepared) return
        cache.listFiles()?.filter { it.isFile && it.name.startsWith("glyph-preview-") && it.name.endsWith(".wav") }
            ?.forEach { it.delete() }
        prepared = true
    }
}

/** Bounded private PCM16 WAV. Keep stereo channels, sample rate and decoded sample
 * count; float input is quantized only for audible preview. No extra decoder pass. */
internal class PreviewWavWriter(file: File, val rate: Int, val channels: Int) : Closeable {
    init { require(rate in 8000..96000 && channels in 1..2) }
    private val output = RandomAccessFile(file, "rw")
    private var bytes = 0
    private var finished = false
    private val scratch = ByteArray(8192)

    init {
        try {
            output.setLength(0)
            output.write(ByteArray(44))
        } catch (e: Throwable) {
            output.close()
            throw e
        }
    }

    fun append(source: ByteBuffer, floating: Boolean) {
        check(!finished)
        val input = source.duplicate().order(ByteOrder.nativeOrder())
        val sampleBytes = if (floating) 4 else 2
        require(input.remaining() % (channels * sampleBytes) == 0)
        val additional = input.remaining() / sampleBytes * 2L
        require(bytes + additional <= rate.toLong() * channels * 2 * MAX_SECONDS)
        while (input.hasRemaining()) {
            val count = minOf(input.remaining() / sampleBytes, scratch.size / 2)
            repeat(count) { i ->
                val value = if (floating) {
                    val sample = input.float
                    require(sample.isFinite())
                    (sample.coerceIn(-1f, 1f) * 32768f).roundToInt().coerceIn(-32768, 32767)
                } else input.short.toInt()
                scratch[i * 2] = value.toByte()
                scratch[i * 2 + 1] = (value shr 8).toByte()
            }
            output.write(scratch, 0, count * 2)
            bytes += count * 2
        }
    }

    fun finish() {
        check(!finished && bytes > 0)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36 + bytes)
        header.put("WAVEfmt ".toByteArray(Charsets.US_ASCII)).putInt(16).putShort(1)
        header.putShort(channels.toShort()).putInt(rate).putInt(rate * channels * 2)
        header.putShort((channels * 2).toShort()).putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII)).putInt(bytes)
        output.seek(0)
        output.write(header.array())
        finished = true
    }

    override fun close() = output.close()
}
