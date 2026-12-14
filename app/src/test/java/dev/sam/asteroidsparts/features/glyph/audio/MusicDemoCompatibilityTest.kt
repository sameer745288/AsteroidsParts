package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationDemo
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import dev.sam.asteroidsparts.features.glyph.engine.previewStrips
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.security.MessageDigest

class MusicDemoCompatibilityTest {
    @Test fun allSixAnimationsMatchCommittedBaselineChannelForChannel() {
        // SHA-256 of every big-endian channel integer, all 504 frames. Obtained by
        // compiling the retained, unmodified 80dc13e pure generator and renderer.
        val baseline = mapOf(
            "BEAT_TRIGGER / BRIGHTNESS_PULSE" to "5f73e0216cc3d37b04db1d5ffca959f6fa1a8d42c25121a272f72895f250c161",
            "BEAT_TRIGGER / PROGRESS_FILL" to "3aa924cd4ca65893b9c64d990d09214d2fe6fc282ca6d85433869fbbe0b91a64",
            "BAND_INTENSITY / BRIGHTNESS_PULSE" to "1897705e433f93f578915aa9ccc51db00c934fc0f20dc6c9dd8b5959a0db3cc1",
            "BAND_INTENSITY / PROGRESS_FILL" to "28555cd2c3dda33422432a702570cf36bf635e990b301efa1a2b862b4284820c",
            "INVERTED_BAND_INTENSITY / BRIGHTNESS_PULSE" to "3e41522971f3f699158e22e36955643368e44f78a04e1e9c62805cedbae985fe",
            "INVERTED_BAND_INTENSITY / PROGRESS_FILL" to "f096d80d2f837ed9d95f2a3da0f0780751cb13eb179869089e44a16b97a853c1",
        )
        for (mode in MusicVisualizationMode.entries) for (style in MusicAnimationStyle.entries) {
            val animation = MusicVisualizationDemo.create(mode, style)
            assertEquals(504, animation.frameCount)
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = ByteBuffer.allocate(4)
            for (index in 0 until animation.frameCount) for (channel in animation[index].copyChannels()) {
                bytes.clear(); bytes.putInt(channel); digest.update(bytes.array())
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            assertEquals("$mode / $style", baseline["$mode / $style"], actual)
        }
    }

    @Test fun singleProjectionPreservesAllChannelsAndOriginalStripPeaksAtEveryBrightness() {
        val raw = IntArray(36) { (it * 117) % 4096 }
        val frame = GlyphFrame.of(raw)
        for (level in 1..8) {
            val brightness = level / 8f
            val expected = frame.previewStrips(brightness)
            val actual = frame.toPreviewLevels(brightness)
            assertEquals(expected.upperLeft, actual.upperLeft, 0f)
            assertEquals(expected.right, actual.right, 0f)
            assertEquals(expected.lowerLeft, actual.lowerLeft, 0f)
            val scale = (0.25f + brightness * 0.75f) / 4095
            for (channel in raw.indices) assertEquals(raw[channel] * scale, actual.channels!![channel], 0f)
        }
        assertArrayEquals(raw, frame.copyChannels())
    }
}
