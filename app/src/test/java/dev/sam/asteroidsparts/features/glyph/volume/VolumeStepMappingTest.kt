package dev.sam.asteroidsparts.features.glyph.volume

import org.junit.Assert.*
import org.junit.Test

/** Independent integer-rational reference, not another copy of the float generator. */
class VolumeStepMappingTest {
    private fun reference(index: Int, minimum: Int, maximum: Int): IntArray {
        val denominator = (maximum - minimum).toLong()
        val numerator = (index - minimum).toLong() * 11
        val full = (numerator / denominator).toInt()
        val remainder = numerator % denominator
        val edge = ((2 * remainder * 4095 + denominator) / (2 * denominator)).toInt()
        return IntArray(36) { channel -> when {
            channel !in 20..30 -> 0
            channel - 20 < full -> 4095
            channel - 20 == full -> edge
            else -> 0
        } }
    }

    @Test fun allSixteenNativeIndicesMatchTheExactLinearReference() {
        for (index in 0..15) assertArrayEquals("native index=$index",
            reference(index, 0, 15), MediaVolumeReading(index, 0, 15).frame().copyChannels())
    }

    @Test fun ownerReferenceExamplesHaveTheExpectedFullAndFractionalChannels() {
        val examples = listOf(0 to (0 to 0), 1 to (0 to 3003), 3 to (2 to 819),
            5 to (3 to 2730), 8 to (5 to 3549), 10 to (7 to 1365), 12 to (8 to 3276), 15 to (11 to 0))
        for ((index, expected) in examples) {
            val raw = MediaVolumeReading(index, 0, 15).frame().copyChannels()
            assertEquals(expected.first, raw.count { it == 4095 })
            assertEquals(expected.second, raw.firstOrNull { it in 1..4094 } ?: 0)
        }
    }

    @Test fun ascendingAndDescendingStepsAreDistinctMonotonicPrefixesWithOneBoundary() {
        val frames = (0..15).map { MediaVolumeReading(it, 0, 15).frame().copyChannels() }
        assertEquals(16, frames.map { it.toList() }.toSet().size)
        for ((lower, higher) in frames.zipWithNext()) {
            assertTrue(lower.indices.all { lower[it] <= higher[it] })
            assertTrue(lower.sum() < higher.sum())
        }
        for ((higher, lower) in frames.reversed().zipWithNext())
            assertTrue(higher.indices.all { higher[it] >= lower[it] })
        for (frame in frames) {
            assertTrue(frame.count { it in 1..4094 } <= 1)
            assertTrue(frame.indices.filter { it !in 20..30 }.all { frame[it] == 0 })
            val lastLit = (20..30).lastOrNull { frame[it] > 0 }
            if (lastLit != null) {
                assertTrue((20 until lastLit).all { frame[it] == 4095 })
                assertTrue((lastLit + 1..30).all { frame[it] == 0 })
            }
        }
    }

    @Test fun alternateNativeRangesUseTheirOwnDenominatorAndRemainDistinct() {
        for ((minimum, maximum) in listOf(0 to 7, 2 to 12, 5 to 20, 0 to 30, 0 to 50, 10 to 110)) {
            val frames = (minimum..maximum).map { index ->
                MediaVolumeReading(index, minimum, maximum).frame().copyChannels().also {
                    for (channel in 0..35) {
                        val coverage = if (channel !in 20..30) 0.0 else
                            ((index - minimum) * 11.0 / (maximum - minimum) - (channel - 20)).coerceIn(0.0, 1.0)
                        // Nearest 12-bit quantization; Float can select either neighbor at
                        // an exact half-unit tie (e.g. 2866.5). Full/off channels stay exact.
                        assertEquals("range=$minimum..$maximum index=$index channel=$channel",
                            coverage * 4095, it[channel].toDouble(), 0.51)
                        if (coverage == 0.0 || coverage == 1.0) assertEquals((coverage * 4095).toInt(), it[channel])
                    }
                }.toList()
            }
            assertEquals(maximum - minimum + 1, frames.toSet().size)
            assertTrue(frames.first().all { it == 0 })
            assertEquals(List(11) { 4095 }, frames.last().slice(20..30))
        }
    }

    @Test fun nativeMinimumAndMuteAreExactlyOffWhileMaximumIsExactlyFull() {
        assertTrue(MediaVolumeReading(0, 0, 15).frame().isOff())
        assertTrue(MediaVolumeReading(15, 0, 15, muted = true).frame().isOff())
        val full = MediaVolumeReading(15, 0, 15).frame().copyChannels()
        assertTrue((20..30).all { full[it] == 4095 })
        assertTrue(full.indices.filter { it !in 20..30 }.all { full[it] == 0 })
    }
}
