package dev.sam.asteroidsparts.features.glyph.audio.visualization

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import org.junit.Assert.*
import org.junit.Test

class MusicAnimationStyleTest {
    private fun audio(time: Long, activity: Double = 0.42, bass: Double = 1.0, mid: Double = 0.0,
        treble: Double = 0.0, count: Long = 0, beatAt: Long? = null, beat: Boolean = false,
        silent: Boolean = false) = AudioAnalysisFrame(DoubleArray(15) { it / 15.0 },
        if (silent) 0.0 else 0.2, if (silent) 0.0 else activity, activity,
        bass, mid, treble, 1.0, silent, false, true, beat, count, beatAt,
        waveformTimestampMs = time, fftTimestampMs = time)

    private fun engine(mode: MusicVisualizationMode, style: MusicAnimationStyle) =
        MusicVisualizationEngine().apply { configure(mode, style, 0) }

    private fun fill(frame: GlyphFrame) {
        val values = frame.copyChannels()
        for (strip in GlyphStrip.entries) {
            val group = strip.channels.map { values[it] }
            assertTrue(group.zipWithNext().all { it.first >= it.second })
            assertTrue(group.count { it in 1..4094 } <= 1)
            val offAt = group.indexOfFirst { it == 0 }
            if (offAt >= 0) assertTrue(group.drop(offAt).all { it == 0 })
        }
    }
    private fun uniform(frame: GlyphFrame) {
        val values = frame.copyChannels()
        for (strip in GlyphStrip.entries) assertEquals(1, strip.channels.map { values[it] }.distinct().size)
    }

    @Test fun defaultIsBrightnessAndModeAndStyleAreIndependent() {
        val engine = MusicVisualizationEngine()
        assertEquals(MusicAnimationStyle.BRIGHTNESS_PULSE, engine.style)
        engine.setStyle(MusicAnimationStyle.PROGRESS_FILL, 0)
        engine.setMode(MusicVisualizationMode.INVERTED_BAND_INTENSITY, 0)
        assertEquals(MusicAnimationStyle.PROGRESS_FILL, engine.style)
        engine.setStyle(MusicAnimationStyle.BRIGHTNESS_PULSE, 0)
        assertEquals(MusicVisualizationMode.INVERTED_BAND_INTENSITY, engine.mode)
    }

    @Test fun allSixCombinationsAreBoundedAndUseTheSelectedProjection() {
        for (mode in MusicVisualizationMode.entries) for (style in MusicAnimationStyle.entries) {
            val engine = engine(mode, style)
            engine.offer(audio(100, bass = 1.0, mid = 4.0, treble = 9.0,
                count = 1, beatAt = 100, beat = true), 100)
            val frame = engine.render(160)
            assertEquals(36, frame.copyChannels().size)
            assertTrue(frame.copyChannels().all { it in 0..4095 })
            assertFalse("$mode/$style", frame.isOff())
            if (style == MusicAnimationStyle.PROGRESS_FILL) fill(frame) else uniform(frame)
        }
    }

    @Test fun brightnessPulseHasUniformNeighboursAndIndependentFrequencyResponses() {
        val engine = engine(MusicVisualizationMode.BAND_INTENSITY, MusicAnimationStyle.BRIGHTNESS_PULSE)
        engine.offer(audio(0, bass = 1.0, mid = 4.0, treble = 9.0), 0)
        val frame = engine.render(60)
        uniform(frame)
        val values = frame.copyChannels()
        assertTrue(values[0] < values[20] && values[20] < values[31])
        assertEquals((0.42 / kotlin.math.sqrt(14.0) * 4095).toDouble(), values[0].toDouble(), 0.5)
    }

    @Test fun fortyTwoPercentFillHasEightFullOneFractionalAndElevenOffUpperLeftChannels() {
        val engine = engine(MusicVisualizationMode.BAND_INTENSITY, MusicAnimationStyle.PROGRESS_FILL)
        engine.offer(audio(0), 0)
        val frame = engine.render(60)
        val values = frame.copyChannels()
        assertTrue((0..7).all { values[it] == 4095 })
        assertTrue(values[8] in 1..4094)
        assertTrue((9..19).all { values[it] == 0 })
        assertTrue((20..35).all { values[it] == 0 })
        fill(frame)
    }

    @Test fun brightnessAndFillCannotBeConfusedAtTheSameNormalizedEnergy() {
        val frames = MusicAnimationStyle.entries.associateWith { style ->
            engine(MusicVisualizationMode.BAND_INTENSITY, style).apply { offer(audio(0), 0) }.render(60)
        }
        assertTrue((0..19).all { frames.getValue(MusicAnimationStyle.BRIGHTNESS_PULSE).copyChannels()[it] in 1..4094 })
        assertEquals(9, frames.getValue(MusicAnimationStyle.PROGRESS_FILL).copyChannels().count { it > 0 })
        assertFalse(frames.values.first().sameChannels(frames.values.last()))
    }

    @Test fun beatEnvelopeDrivesSynchronizedExpansionAndContractionWithoutPeriodicTriggers() {
        val engine = engine(MusicVisualizationMode.BEAT_TRIGGER, MusicAnimationStyle.PROGRESS_FILL)
        engine.offer(audio(100, activity = 0.8, count = 1, beatAt = 100, beat = true), 100)
        val attack = engine.render(115)
        val peak = engine.render(130)
        val decay = engine.render(280)
        for (frame in listOf(attack, peak, decay)) fill(frame)
        for (strip in GlyphStrip.entries) {
            val a = strip.fraction(attack)
            val p = strip.fraction(peak)
            val d = strip.fraction(decay)
            assertTrue(a < p && d < p)
            assertEquals(0.8, p.toDouble(), 0.05) // Same envelope fraction, different strip counts.
        }
        for (time in 300L..2000L step 100) {
            engine.offer(audio(time, activity = 0.8, count = 1, beatAt = 100), time)
            if (time >= 500) assertTrue(engine.render(time).isOff())
        }
        assertEquals(1L, engine.observedBeatEvents)
    }

    @Test fun beatBrightnessIsSynchronizedAcrossAllThirtySixChannels() {
        val engine = engine(MusicVisualizationMode.BEAT_TRIGGER, MusicAnimationStyle.BRIGHTNESS_PULSE)
        engine.offer(audio(100, count = 1, beatAt = 100, beat = true), 100)
        val frame = engine.render(130)
        assertEquals(1, frame.copyChannels().distinct().size)
        assertEquals(1720, frame.copyChannels()[0])
    }

    @Test fun invertedEnergyIsComplementaryInBothStylesAndSilenceDoesNotBecomeFull() {
        for (style in MusicAnimationStyle.entries) {
            val normal = engine(MusicVisualizationMode.BAND_INTENSITY, style)
            val inverted = engine(MusicVisualizationMode.INVERTED_BAND_INTENSITY, style)
            val input = audio(0, activity = 1.0, bass = 1.0, mid = 4.0, treble = 9.0)
            normal.offer(input, 0); inverted.offer(input, 0)
            val a = normal.render(60)
            val b = inverted.render(60)
            for (strip in GlyphStrip.entries) assertEquals(1.0, (strip.fraction(a) + strip.fraction(b)).toDouble(), 0.001)
            inverted.offer(audio(100, silent = true), 100)
            assertTrue(inverted.render(280).isOff())
        }
    }

    @Test fun allSixCombinationsStayOffForCapturedSilence() {
        for (mode in MusicVisualizationMode.entries) for (style in MusicAnimationStyle.entries) {
            val engine = engine(mode, style)
            engine.offer(audio(0, silent = true), 0)
            assertTrue(engine.render(60).isOff())
        }
    }

    @Test fun switchingStyleClearsOldPulseAndRequiresFreshEvents() {
        val engine = engine(MusicVisualizationMode.BEAT_TRIGGER, MusicAnimationStyle.BRIGHTNESS_PULSE)
        val old = audio(100, count = 1, beatAt = 100, beat = true)
        engine.offer(old, 100); assertFalse(engine.render(130).isOff())
        engine.setStyle(MusicAnimationStyle.PROGRESS_FILL, 140)
        assertTrue(engine.render(140).isOff())
        assertFalse(engine.offer(old, 150))
        engine.offer(audio(160, count = 1, beatAt = 100), 160)
        assertTrue(engine.render(190).isOff())
        engine.offer(audio(300, count = 2, beatAt = 300, beat = true), 300)
        val fresh = engine.render(330)
        assertFalse(fresh.isOff()); fill(fresh)
        engine.setStyle(MusicAnimationStyle.PROGRESS_FILL, 330)
        assertSame(fresh, engine.render(330))
    }

    @Test fun demoUsesTheSameRendererForEveryModeAndStyle() {
        for (mode in MusicVisualizationMode.entries) for (style in MusicAnimationStyle.entries) {
            val animation = MusicVisualizationDemo.create(mode, style)
            assertEquals(504, animation.frameCount)
            val engine = engine(mode, style)
            var nextAnalysis = 0L
            for (index in 0 until animation.frameCount) {
                val time = index * 1000L / GlyphAnimation.FPS
                if (time >= nextAnalysis) {
                    engine.offer(MusicVisualizationDemo.sample(time), time)
                    nextAnalysis += 50
                }
                assertTrue("$mode/$style frame=$index", engine.render(time).sameChannels(animation[index]))
                if (style == MusicAnimationStyle.PROGRESS_FILL) fill(animation[index]) else uniform(animation[index])
            }
        }
    }
}
