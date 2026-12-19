package dev.sam.asteroidsparts.features.glyph.animations

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class GeneratedClip(
    val animation: GlyphAnimation,
    val metadata: String,
    val previewAudio: File? = null,
)

/** The message is shown to the user as is. */
internal class AudioImportException(message: String) : IllegalArgumentException(message)

private fun requireAudio(condition: Boolean, message: () -> String) {
    if (!condition) throw AudioImportException(message())
}

internal suspend fun importAudio(
    context: Context, uri: Uri, mode: GeneratorMode, style: MusicAnimationStyle,
    previewAudio: File,
    progress: (Float) -> Unit,
): GeneratedClip {
    require(uri.scheme == "content") { "Choose a local audio document" }
    val job = currentCoroutineContext()
    // Some document providers return non-seekable pipes. Bound actual bytes, not provider metadata.
    val input = File.createTempFile("glyph-import-", ".tmp", context.cacheDir)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use { source ->
            input.outputStream().use { output ->
                val bytes = ByteArray(65536)
                var total = 0L
                while (true) {
                    job.ensureActive()
                    val read = source.read(bytes)
                    if (read < 0) break
                    check(read > 0) { "Audio source made no progress" }
                    total += read
                    requireAudio(total <= 32L * 1024 * 1024) { "This file is too large. Choose one up to 32 MB." }
                    output.write(bytes, 0, read)
                }
            }
        }
        job.ensureActive()
        return decodeAudio(input, mode, style, previewAudio, progress)
    } finally {
        input.delete()
    }
}

internal suspend fun decodeAudio(
    input: File, mode: GeneratorMode, style: MusicAnimationStyle,
    previewAudio: File? = null,
    progress: (Float) -> Unit,
): GeneratedClip {
    val job = currentCoroutineContext()
    val extractor = MediaExtractor()
    var wav: PreviewWavWriter? = null
    try {
        extractor.setDataSource(input.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw AudioImportException("This file has no audio that can be used. Try another file.")
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        val duration = format.getLong(MediaFormat.KEY_DURATION, -1L)
        requireAudio(duration <= MAX_SECONDS * 1_000_000L) { "This audio is too long. Choose one up to $MAX_SECONDS seconds." }
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        requireAudio(channels in 1..2 && rate in 8000..96000) { "Choose a mono or stereo file with a sample rate of 8–96 kHz." }
        var generator: OfflineGenerator? = null
        fun consume(buffer: ByteBuffer, pcm: MediaFormat) {
            job.ensureActive()
            val outputRate = pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val stream = generator ?: OfflineGenerator(outputRate, mode, style).also { generator = it }
            require(stream.rate == outputRate) { "Changing sample rate" }
            val encoding = pcm.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            require(encoding == AudioFormat.ENCODING_PCM_16BIT || encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                "Unsupported PCM encoding"
            }
            val outputChannels = pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val floating = encoding == AudioFormat.ENCODING_PCM_FLOAT
            // Analyze and retain the very same decoded samples, not a second provider read.
            val audio = buffer.duplicate()
            stream.consume(buffer, outputChannels, floating)
            if (previewAudio != null) {
                val writer = wav ?: PreviewWavWriter(previewAudio, outputRate, outputChannels).also { wav = it }
                require(writer.rate == outputRate && writer.channels == outputChannels) { "Changing audio format" }
                writer.append(audio, floating)
            }
            val expected = if (duration > 0) duration else MAX_SECONDS * 1_000_000L
            progress((stream.count * 1_000_000f / outputRate / expected).coerceAtMost(1f))
        }
        progress(0f)
        val deadline = SystemClock.elapsedRealtime() + 90_000
        fun checkTime() {
            job.ensureActive()
            check(SystemClock.elapsedRealtime() < deadline) { "Decoder timed out" }
        }
        if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
            val buffer = ByteBuffer.allocateDirect(1024 * 1024)
            while (extractor.sampleTime >= 0) {
                checkTime()
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                require(size > 0)
                buffer.position(0).limit(size)
                consume(buffer, format)
                extractor.advance()
            }
        } else {
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                var ended = false
                while (true) {
                    checkTime()
                    val index = if (ended) -1 else codec.dequeueInputBuffer(5000)
                    if (index >= 0) {
                        val buffer = requireNotNull(codec.getInputBuffer(index))
                        val time = extractor.sampleTime
                        val size = extractor.readSampleData(buffer, 0)
                        ended = size < 0
                        codec.queueInputBuffer(index, 0, maxOf(0, size), maxOf(0L, time),
                            if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!ended) extractor.advance()
                    }
                    val out = codec.dequeueOutputBuffer(info, 5000)
                    if (out >= 0) {
                        try {
                            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                val buffer = requireNotNull(codec.getOutputBuffer(out))
                                buffer.position(info.offset).limit(info.offset + info.size)
                                consume(buffer, codec.getOutputFormat(out))
                            }
                        } finally {
                            codec.releaseOutputBuffer(out, false)
                        }
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            } finally {
                codec.release()
            }
        }
        val stream = requireNotNull(generator) { "Empty audio track" }
        val actual = stream.count * 1_000_000L / stream.rate
        require(duration <= 0 || kotlin.math.abs(actual - duration) <= 150_000) {
            "Incomplete or discontinuous audio"
        }
        val animation = stream.finish()
        wav?.finish()
        return GeneratedClip(animation, "$mime · ${stream.rate} Hz · $channels ch · ${actual / 1000} ms", previewAudio)
    } finally {
        try { wav?.close() } finally { extractor.release() }
    }
}
