package dev.sam.asteroidsparts.features.glyph.animations

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioImportTest {
    @Test fun extractOneSecondWavAndRejectCorruption() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("tone", ".wav", context.cacheDir)
        val preview = File.createTempFile("preview", ".wav", context.cacheDir)
        try {
            val rate = 16000
            val wav = ByteBuffer.allocate(44 + rate * 2).order(ByteOrder.LITTLE_ENDIAN)
            wav.put("RIFF".toByteArray()).putInt(36 + rate * 2).put("WAVEfmt ".toByteArray())
            wav.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            wav.put("data".toByteArray()).putInt(rate * 2)
            repeat(rate) { wav.putShort((16000 * sin(2 * PI * it * 960 / rate)).toInt().toShort()) }
            file.writeBytes(wav.array())
            suspend fun decode() = decodeAudio(file, GeneratorMode.SMOOTH, MusicAnimationStyle.BRIGHTNESS_PULSE, preview) {}
            val result = decode()
            assertEquals(60, result.animation.frameCount)
            assertFalse(result.animation[20].isOff())
            assertEquals(preview, result.previewAudio)
            assertTrue(wav.array().contentEquals(preview.readBytes()))
            file.writeText("invalid audio")
            assertTrue(runCatching { decode() }.isFailure)
        } finally {
            file.delete()
            preview.delete()
        }
    }
}
