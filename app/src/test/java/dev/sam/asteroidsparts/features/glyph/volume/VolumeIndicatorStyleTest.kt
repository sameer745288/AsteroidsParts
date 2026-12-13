package dev.sam.asteroidsparts.features.glyph.volume

import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import org.junit.Assert.*
import org.junit.Test

class VolumeIndicatorStyleTest {
    private val roundedCounts = listOf(0, 1, 1, 2, 3, 4, 4, 5, 6, 7, 7, 8, 9, 10, 10, 11)

    @Test fun fractionalStylePreservesAllSixteenExistingRawFramesExactly() {
        for (index in 0..15) {
            val frame = MediaVolumeReading(index, 0, 15).frame(VolumeIndicatorStyle.FRACTIONAL_FILL)
            assertTrue(frame.sameChannels(GlyphGeneratedPatterns.level(GlyphStrip.RIGHT, index / 15f)))
        }
    }

    @Test fun roundedStyleHasExactlyTheExpectedCountAtEveryNativeIndex() {
        for (index in 0..15) {
            val raw = MediaVolumeReading(index, 0, 15).frame(VolumeIndicatorStyle.ROUNDED_FILL).copyChannels()
            assertEquals(roundedCounts[index], raw.count { it == 4095 })
            assertTrue(raw.all { it == 0 || it == 4095 })
            assertEquals((20 until 20 + roundedCounts[index]).toList(), raw.indices.filter { raw[it] > 0 })
        }
    }

    @Test fun positiveRoundedVolumeIsVisibleEvenOnVeryLargeOrNonzeroMinimumRanges() {
        for ((minimum, maximum) in listOf(0 to 50, 2 to 1000, 0 to Int.MAX_VALUE)) {
            val raw = MediaVolumeReading(minimum + 1, minimum, maximum).frame(VolumeIndicatorStyle.ROUNDED_FILL).copyChannels()
            assertEquals(1, raw.count { it > 0 }); assertEquals(4095, raw[20])
        }
    }

    @Test fun bothStylesAreMonotonicInBothDirectionsAcrossAlternateRanges() {
        for (style in VolumeIndicatorStyle.entries) for ((minimum, maximum) in listOf(0 to 15, 2 to 12, 5 to 20, 0 to 50)) {
            val frames = (minimum..maximum).map { MediaVolumeReading(it, minimum, maximum).frame(style).copyChannels() }
            for ((lower, upper) in frames.zipWithNext()) assertTrue(lower.indices.all { lower[it] <= upper[it] })
            for ((upper, lower) in frames.reversed().zipWithNext()) assertTrue(upper.indices.all { upper[it] >= lower[it] })
            assertTrue(frames.first().all { it == 0 })
            assertEquals(List(11) { 4095 }, frames.last().slice(20..30))
        }
    }

    @Test fun minimumMuteInvalidAndFixedRangesAreOffInBothStyles() {
        for (style in VolumeIndicatorStyle.entries) for (reading in listOf(
            MediaVolumeReading(2, 2, 15), MediaVolumeReading(15, 0, 15, muted = true),
            MediaVolumeReading(-3, 0, 15), MediaVolumeReading(0, 0, 0), MediaVolumeReading(0, 2, 1),
            MediaVolumeReading(5, -1, 15), MediaVolumeReading(5, 0, 15, fixed = true))) assertTrue(reading.frame(style).isOff())
    }

    @Test fun alternateRoundedRangesFollowRoundingAndClampWithExactZeroTails() {
        for ((minimum, maximum) in listOf(2 to 12, 0 to 30, 5 to 55)) for (index in minimum..maximum) {
            val expected = if (index == minimum) 0 else
                kotlin.math.floor((index - minimum) * 11.0 / (maximum - minimum) + 0.5).toInt().coerceIn(1, 11)
            val raw = MediaVolumeReading(index, minimum, maximum).frame(VolumeIndicatorStyle.ROUNDED_FILL).copyChannels()
            assertEquals(expected, raw.count { it > 0 })
            assertTrue(raw.indices.all { raw[it] == if (it in 20 until 20 + expected) 4095 else 0 })
        }
        assertEquals(11, MediaVolumeReading(Int.MAX_VALUE, 0, 15).frame(VolumeIndicatorStyle.ROUNDED_FILL).copyChannels().count { it > 0 })
    }

    @Test fun defaultSimulatedPreviewPreservesEveryExistingFractionalFrame() {
        val animation = GlyphGeneratedPatterns.volume(GlyphStrip.RIGHT)
        for (index in 0 until animation.frameCount) {
            val amount = when {
                index < 60 -> index / 59f
                index < 90 -> 1f
                index < 150 -> 1f - (index - 90) / 59f
                else -> 0f
            }
            assertTrue(animation[index].sameChannels(GlyphGeneratedPatterns.level(GlyphStrip.RIGHT, amount.coerceIn(0f, 1f))))
        }
    }

    @Test fun previewAndLiveProjectionShareTheSelectedStyle() {
        for (style in VolumeIndicatorStyle.entries) {
            val preview = GlyphGeneratedPatterns.volume(GlyphStrip.RIGHT, style)
            for (index in 0..59) assertTrue(preview[index].sameChannels(MediaVolumeReading(index, 0, 59).frame(style)))
            for (index in 60..89) assertEquals(List(11) { 4095 }, preview[index].copyChannels().slice(20..30))
            for (index in 150..179) assertTrue(preview[index].isOff())
        }
    }
}
