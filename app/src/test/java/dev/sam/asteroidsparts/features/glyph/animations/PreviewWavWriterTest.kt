package dev.sam.asteroidsparts.features.glyph.animations

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Test

class PreviewWavWriterTest {
    private fun withFile(test: (File) -> Unit) {
        val file = File.createTempFile("glyph-wav-test-", ".wav")
        try { test(file) } finally { file.delete() }
    }

    @Test fun stereoPcmIsPreservedAcrossChunks() = withFile { file ->
        PreviewWavWriter(file, 48000, 2).use { writer ->
            val input = ByteBuffer.allocate(12).order(ByteOrder.nativeOrder())
            input.putShort(999).putShort(-32768).putShort(32767).putShort(1200).putShort(-1200).putShort(999)
            input.position(2).limit(6)
            writer.append(input, false)
            check(input.position() == 2 && input.limit() == 6)
            input.position(6).limit(10)
            writer.append(input, false)
            writer.finish()
        }
        val bytes = file.readBytes()
        val wav = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        check(bytes.size == 52)
        check(String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF")
        check(wav.getInt(4) == 44 && wav.getShort(20).toInt() == 1)
        check(wav.getShort(22).toInt() == 2 && wav.getInt(24) == 48000)
        check(wav.getInt(28) == 192000 && wav.getShort(32).toInt() == 4)
        check(wav.getInt(40) == 8)
        check((0..3).map { wav.getShort(44 + it * 2).toInt() } == listOf(-32768, 32767, 1200, -1200))
    }

    @Test fun floatQuantizationPreservesSampleCount() = withFile { file ->
        PreviewWavWriter(file, 16000, 1).use { writer ->
            val input = ByteBuffer.allocate(20).order(ByteOrder.nativeOrder())
            listOf(-2f, -.5f, 0f, .5f, 2f).forEach { input.putFloat(it) }
            input.flip()
            writer.append(input, true)
            writer.finish()
        }
        val wav = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        check(wav.getInt(40) == 10)
        check((0..4).map { wav.getShort(44 + it * 2).toInt() } == listOf(-32768, -16384, 0, 16384, 32767))
    }

    @Test fun rejectsMalformedOrNonfiniteSamplesAndEmptyOutput() = withFile { file ->
        PreviewWavWriter(file, 8000, 2).use { writer ->
            check(runCatching { writer.append(ByteBuffer.allocate(2), false) }.isFailure)
            val invalid = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putFloat(Float.NaN).putFloat(0f)
            invalid.flip()
            check(runCatching { writer.append(invalid, true) }.isFailure)
            check(runCatching { writer.finish() }.isFailure)
        }
    }

    @Test fun boundsDecodedDurationAndRejectsWritesAfterFinish() = withFile { file ->
        PreviewWavWriter(file, 8000, 1).use { writer ->
            val second = ByteBuffer.allocate(16000)
            repeat(30) { writer.append(second, false) }
            check(runCatching { writer.append(ByteBuffer.allocate(2), false) }.isFailure)
            writer.finish()
            check(runCatching { writer.append(ByteBuffer.allocate(2), false) }.isFailure)
        }
        check(file.length() == 44L + 480000L)
    }
}
