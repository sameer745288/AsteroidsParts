package dev.sam.asteroidsparts.features.glyph.audio.visualization

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisEngine
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFixtures
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.engine.previewChannels
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import org.junit.Assert.*
import org.junit.Test

class MusicSpatialFillTest {
    private fun audio(time: Long, bass: Double = 1.0, mid: Double = 0.0, treble: Double = 0.0,
        activity: Double = 0.6, silent: Boolean = false, count: Long = 0, beatAt: Long? = null,
        beat: Boolean = false) = AudioAnalysisFrame(DoubleArray(15) { it / 15.0 },
        if (silent) 0.0 else 0.2, if (silent) 0.0 else activity, activity,
        bass, mid, treble, 1.0, silent, false, true, beat, count, beatAt,
        waveformTimestampMs = time, fftTimestampMs = time)

    private fun engine(mode: MusicVisualizationMode = MusicVisualizationMode.BAND_INTENSITY) =
        MusicVisualizationEngine().apply { configure(mode,
            if (mode == MusicVisualizationMode.BEAT_TRIGGER) MusicAnimationStyle.BRIGHTNESS_PULSE else MusicAnimationStyle.PROGRESS_FILL, 0) }

    private fun assertCoherent(frame: GlyphFrame) {
        val values = frame.copyChannels()
        assertEquals(36, values.size)
        assertTrue(values.all { it in 0..4095 })
        for (strip in GlyphStrip.entries) {
            val group = strip.channels.map { values[it] }
            assertTrue("$strip has multiple dim interior segments: $group", group.count { it in 1..4094 } <= 1)
            assertTrue("$strip is not a contiguous monotonic fill: $group", group.zipWithNext().all { it.first >= it.second })
        }
    }

    @Test fun fullSegmentsStayUniformWithAtMostOneFractionalBoundary() {
        for (mode in listOf(MusicVisualizationMode.BAND_INTENSITY, MusicVisualizationMode.INVERTED_BAND_INTENSITY)) {
            val engine = engine(mode)
            engine.offer(audio(0, bass = 1.0, mid = 4.0, treble = 9.0, activity = 0.9), 0)
            for (time in 0L..120L) assertCoherent(engine.render(time))
        }
    }

    @Test fun increasingEnergyExpandsContiguouslyAndLowerEnergyContractsSmoothly() {
        val engine = engine()
        engine.offer(audio(0, activity = 0.3), 0)
        var previous = engine.render(0).copyChannels()
        for (time in 1L..60L) {
            val frame = engine.render(time)
            val next = frame.copyChannels()
            assertCoherent(frame)
            assertTrue(next.indices.all { next[it] >= previous[it] })
            previous = next
        }
        engine.offer(audio(70, activity = 0.8), 70)
        for (time in 70L..130L) {
            val next = engine.render(time).copyChannels()
            assertTrue(next.indices.all { next[it] >= previous[it] })
            previous = next
        }
        engine.offer(audio(140, activity = 0.1), 140)
        for (time in 140L..320L) {
            val frame = engine.render(time)
            val next = frame.copyChannels()
            assertCoherent(frame)
            assertTrue(next.indices.all { next[it] <= previous[it] })
            previous = next
        }
    }

    @Test fun fractionalEdgeHasSmoothQuarterHalfAndThreeQuarterCoverage() {
        val engine = engine()
        fun render(fraction: Double): IntArray {
            engine.reset(0)
            engine.offer(audio(0, activity = fraction), 0)
            return engine.render(60).copyChannels()
        }
        val quarter = render(8.25 / 20)
        val half = render(8.5 / 20)
        val threeQuarter = render(8.75 / 20)
        for (channel in 0..7) {
            assertEquals(4095, quarter[channel])
            assertEquals(4095, half[channel])
            assertEquals(4095, threeQuarter[channel])
        }
        assertEquals(640, quarter[8])
        assertEquals(2048, half[8])
        assertEquals(3455, threeQuarter[8])
        assertTrue(threeQuarter.drop(9).all { it == 0 })
    }

    @Test fun tinyOscillationAroundAWholeSegmentDoesNotFlickerNeighbours() {
        val engine = engine()
        engine.offer(audio(0, activity = 0.5), 0)
        engine.render(60)
        for (time in 100L..2000L step 50) {
            engine.offer(audio(time, activity = 0.5 + if (time % 100 == 0L) 0.0001 else -0.0001), time)
            val frame = engine.render(time + 25)
            val values = frame.copyChannels()
            assertCoherent(frame)
            assertTrue(values.take(10).all { it == 4095 })
            assertTrue(values.drop(10).all { it == 0 })
        }
    }

    @Test fun eachRealFrequencyRegionDrivesItsIntendedPhysicalStrip() {
        for ((bin, strip) in listOf(2 to GlyphStrip.UPPER_LEFT, 16 to GlyphStrip.RIGHT, 64 to GlyphStrip.LOWER_LEFT)) {
            val analysis = AudioAnalysisEngine()
            val frame = AudioAnalysisFixtures.process(analysis, 0, bin = bin)
            val engine = engine()
            engine.offer(frame, 0)
            val output = engine.render(60)
            val values = output.copyChannels()
            assertTrue("$strip should respond to bin $bin", strip.channels.any { values[it] > 0 })
            assertTrue(values.indices.filter { it !in strip.channels }.all { values[it] == 0 })
            assertCoherent(output)
        }
    }

    @Test fun beatPulseIsUniformAcrossAllChannelsThroughoutItsEnvelope() {
        val engine = engine(MusicVisualizationMode.BEAT_TRIGGER)
        engine.offer(audio(100, bass = 1.0, mid = 0.01, treble = 0.001, count = 1, beatAt = 100, beat = true), 100)
        for (time in 100L..480L) {
            val values = engine.render(time).copyChannels()
            assertEquals("unsynchronized pulse at $time", 1, values.distinct().size)
        }
        assertTrue(engine.render(500).isOff())
        assertEquals(1L, engine.observedBeatEvents)
    }

    @Test fun overlappingOnsetsStillUseUniformBoundedPulseBrightness() {
        val engine = engine(MusicVisualizationMode.BEAT_TRIGGER)
        engine.offer(audio(0, activity = 0.9, count = 1, beatAt = 0, beat = true), 0)
        engine.render(30)
        engine.offer(audio(100, activity = 0.8, count = 2, beatAt = 100, beat = true), 100)
        val values = engine.render(130).copyChannels()
        assertEquals(1, values.distinct().size)
        assertTrue(values.all { it in 1..4095 })
        assertEquals(2L, engine.observedBeatEvents)
    }

    @Test fun invertedResponseEmphasizesComplementaryRegionsAndNeverInvertsSilence() {
        val normal = engine()
        val inverse = engine(MusicVisualizationMode.INVERTED_BAND_INTENSITY)
        val bassOnly = audio(0, activity = 1.0)
        normal.offer(bassOnly, 0); inverse.offer(bassOnly, 0)
        val n = normal.render(60).copyChannels()
        val i = inverse.render(60).copyChannels()
        assertTrue((0..19).all { n[it] == 4095 && i[it] == 0 })
        assertTrue((20..35).all { n[it] == 0 && i[it] == 4095 })
        inverse.offer(audio(100, silent = true), 100)
        assertTrue(inverse.render(280).isOff())
    }

    @Test fun missingSpectralEnergyCannotProduceAnInvertedFullFrame() {
        for (mode in listOf(MusicVisualizationMode.BAND_INTENSITY, MusicVisualizationMode.INVERTED_BAND_INTENSITY)) {
            val engine = engine(mode)
            engine.offer(audio(0, bass = 0.0, mid = 0.0, treble = 0.0), 0)
            assertTrue(engine.render(60).isOff())
        }
    }

    @Test fun quietAndLoudSignalsHaveDifferentExtentWithoutRandomInteriorBrightness() {
        fun output(activity: Double): IntArray {
            val engine = engine()
            engine.offer(audio(0, activity = activity), 0)
            val frame = engine.render(60)
            assertCoherent(frame)
            return frame.copyChannels()
        }
        val quiet = output(0.1)
        val loud = output(0.8)
        assertEquals(2, quiet.count { it == 4095 })
        assertEquals(16, loud.count { it == 4095 })
    }

    @Test fun extremeFinitePowersAndFullActivityRemainBounded() {
        for (mode in MusicVisualizationMode.entries) {
            val engine = engine(mode)
            assertTrue(engine.offer(audio(0, bass = Double.MAX_VALUE, mid = Double.MAX_VALUE,
                treble = Double.MAX_VALUE, activity = 1.0, count = 1, beatAt = 0, beat = true), 0))
            assertTrue(engine.render(60).copyChannels().all { it in 0..4095 })
        }
    }

    @Test fun reusableFillWriterPreservesOtherStripsAndLegacyLinearCoverage() {
        for (strip in GlyphStrip.entries) for (direction in GlyphFillDirection.entries) for (step in 0..100) {
            val values = IntArray(36) { 123 }
            GlyphGeneratedPatterns.writeLevel(values, strip, step / 100f, direction)
            val legacy = GlyphGeneratedPatterns.level(strip, step / 100f, direction).copyChannels()
            assertTrue(values.indices.filter { it !in strip.channels }.all { values[it] == 123 })
            for (channel in strip.channels) {
                val index = if (direction == GlyphFillDirection.FORWARD) channel - strip.channels.first else strip.channels.last - channel
                val independentlyExpected = ((step / 100f * strip.channels.count() - index).coerceIn(0f, 1f) * 4095).toDouble()
                assertEquals(independentlyExpected, values[channel].toDouble(), 0.501)
                assertEquals(legacy[channel], values[channel])
            }
        }
    }

    @Test fun previewProjectionPreservesTheExactRefinedFrameAndUniformInterior() {
        val engine = engine()
        engine.offer(audio(0, activity = 8.5 / 20), 0)
        val frame = engine.render(60)
        val raw = frame.copyChannels()
        val preview = frame.previewChannels(1f)
        for (channel in 0..35) assertEquals(raw[channel] / 4095f, preview[channel], 0.0f)
        assertTrue((0..7).all { preview[it] == 1f })
        assertEquals(2048 / 4095f, preview[8], 0.0f)
        assertTrue(preview.drop(9).all { it == 0f })
        val dim = frame.previewChannels(0.5f)
        for (channel in 0..35) assertEquals(raw[channel] / 4095f * 0.625f, dim[channel], 0.000001f)
        assertArrayEquals(raw, frame.copyChannels())
    }
}
