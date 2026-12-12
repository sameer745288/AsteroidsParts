package dev.sam.asteroidsparts.features.glyph.audio.visualization

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisEngine
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFixtures
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class MusicVisualizationEngineTest {
    private fun audio(time: Long, levels: DoubleArray = DoubleArray(15) { 0.5 },
        amplitude: Double = 0.8, count: Long = 0, beatAt: Long? = null, beat: Boolean = false,
        silent: Boolean = false, valid: Boolean = true, intensity: Double = amplitude,
        bass: Double = 0.1, mid: Double = 0.2, treble: Double = 0.3) =
        AudioAnalysisFrame(levels, if (amplitude > 0) 0.2 else 0.0, amplitude, intensity,
            bass, mid, treble, 1.0, silent, false, valid, beat, count, beatAt,
            waveformTimestampMs = time, fftTimestampMs = time)

    private fun engine(mode: MusicVisualizationMode) = MusicVisualizationEngine().apply { configure(mode, MusicAnimationStyle.PROGRESS_FILL, 0) }
    private fun peak(frame: GlyphFrame) = frame.copyChannels().max()
    private fun off(frame: GlyphFrame) = assertTrue(frame.copyChannels().all { it == 0 })

    @Test fun allModesReturnBoundedFullFramesAndIdleIsOff() {
        for (mode in MusicVisualizationMode.entries) {
            val engine = engine(mode)
            off(engine.render(0))
            engine.offer(audio(100, count = 1, beatAt = 100, beat = true), 100)
            val channels = engine.render(160).copyChannels()
            assertEquals(Phone3aGlyphProfile.CHANNEL_COUNT, channels.size)
            assertTrue(channels.all { it in 0..Phone3aGlyphProfile.FRAME_MAX })
            assertTrue(channels.any { it > 0 })
        }
    }

    @Test fun regionalEnergyFillsExactPhysicalStripGroups() {
        assertEquals(0..19, GlyphStrip.UPPER_LEFT.channels)
        assertEquals(20..30, GlyphStrip.RIGHT.channels)
        assertEquals(31..35, GlyphStrip.LOWER_LEFT.channels)
        for (active in GlyphStrip.entries) {
            val engine = engine(MusicVisualizationMode.BAND_INTENSITY)
            engine.offer(audio(0, amplitude = 0.5, bass = if (active == GlyphStrip.UPPER_LEFT) 1.0 else 0.0,
                mid = if (active == GlyphStrip.RIGHT) 1.0 else 0.0,
                treble = if (active == GlyphStrip.LOWER_LEFT) 1.0 else 0.0), 0)
            val values = engine.render(60).copyChannels()
            val whole = active.channels.count() / 2
            for (channel in values.indices) {
                val index = channel - active.channels.first
                val expected = when {
                    channel !in active.channels -> 0
                    index < whole -> 4095
                    index == whole && active.channels.count() % 2 == 1 -> 2048
                    else -> 0
                }
                assertEquals("strip=$active channel=$channel", expected, values[channel])
            }
        }
    }

    @Test fun processedBandsStayDistinctWithoutIndependentNeighbourBrightness() {
        val levels = DoubleArray(15) { it / 14.0 }
        val before = levels.copyOf()
        fun render(bands: DoubleArray): GlyphFrame {
            val engine = engine(MusicVisualizationMode.BAND_INTENSITY)
            engine.offer(audio(0, bands), 0)
            return engine.render(60)
        }
        val varied = render(levels)
        val flat = render(DoubleArray(15) { 0.0 })
        // Physical geometry uses exact regional powers; the genuine 15 UI bands are untouched.
        assertArrayEquals(before, levels, 0.0)
        assertTrue(varied.sameChannels(flat))
        assertTrue(peak(varied) > 0)
    }

    @Test fun invertedModeComplementsFilledLengthWithinTheSameActivityEnvelope() {
        val bands = engine(MusicVisualizationMode.BAND_INTENSITY)
        val inverse = engine(MusicVisualizationMode.INVERTED_BAND_INTENSITY)
        val input = audio(0, amplitude = 1.0)
        bands.offer(input, 0); inverse.offer(input, 0)
        val b = bands.render(60).copyChannels()
        val i = inverse.render(60).copyChannels()
        for (strip in GlyphStrip.entries) {
            val normalLength = strip.channels.sumOf { b[it] }
            val invertedLength = strip.channels.sumOf { i[it] }
            assertEquals(strip.channels.count() * 4095.0, (normalLength + invertedLength).toDouble(), 1.0)
        }
    }

    @Test fun silenceNeverMakesInvertedModeBrightEvenWithOldBandLevels() {
        for (mode in listOf(MusicVisualizationMode.BAND_INTENSITY, MusicVisualizationMode.INVERTED_BAND_INTENSITY)) {
            val engine = engine(mode)
            engine.offer(audio(0, amplitude = 0.0, intensity = 0.7, silent = true), 0)
            off(engine.render(100))
            engine.offer(audio(200), 200)
            assertTrue(peak(engine.render(260)) > 0)
            engine.offer(audio(300, amplitude = 0.0, intensity = 0.5, silent = false), 300)
            off(engine.render(480))
        }
    }

    @Test fun beatModeUsesRealEventsAndFiniteSmoothPulseEnvelopes() {
        val engine = MusicVisualizationEngine()
        engine.offer(audio(0), 0)
        off(engine.render(60))
        engine.offer(audio(100, count = 1, beatAt = 100, beat = true), 100)
        off(engine.render(100))
        val attack = peak(engine.render(115))
        val maximum = peak(engine.render(130))
        val decay = peak(engine.render(280))
        assertTrue(attack in 1 until maximum)
        assertTrue(decay in 1 until maximum)
        off(engine.render(480))
        assertFalse(engine.needsRendering(480))
        assertEquals(1L, engine.observedBeatEvents)
    }

    @Test fun pulseStrengthFollowsActualProcessedEnergyWithoutBrightnessScaling() {
        fun strength(energy: Double): Int {
            val engine = MusicVisualizationEngine()
            engine.offer(audio(0, DoubleArray(15) { 1.0 }, amplitude = energy, count = 1, beatAt = 0, beat = true), 0)
            return peak(engine.render(30))
        }
        assertEquals((0.2 * 4095).roundToInt(), strength(0.2))
        assertEquals((0.8 * 4095).roundToInt(), strength(0.8))
    }

    @Test fun sustainedAudioNeverGeneratesArtificialPeriodicPulses() {
        val engine = MusicVisualizationEngine()
        for (time in 0..1000 step 100) {
            engine.offer(audio(time.toLong()), time.toLong())
            off(engine.render(time.toLong()))
        }
        engine.offer(audio(1100, count = 1, beatAt = 1100, beat = true), 1100)
        for (time in 1200..3000 step 100) {
            engine.offer(audio(time.toLong(), count = 1, beatAt = 1100), time.toLong())
            if (time >= 1500) off(engine.render(time.toLong()))
        }
        assertEquals(1L, engine.observedBeatEvents)
    }

    @Test fun onsetSurvivesLaterNonBeatUpdatesBeforeRendering() {
        val engine = MusicVisualizationEngine()
        engine.offer(audio(0), 0)
        engine.offer(audio(100, count = 1, beatAt = 100, beat = true), 100)
        engine.offer(audio(150, count = 1, beatAt = 100), 150)
        assertTrue(peak(engine.render(200)) > 0)
        assertEquals(1L, engine.observedBeatEvents)
    }

    @Test fun cumulativeMetadataRecoversKnownLastEventAfterFlagConflation() {
        val engine = MusicVisualizationEngine()
        engine.offer(audio(0), 0)
        engine.offer(audio(200, count = 1, beatAt = 100, beat = false), 200)
        assertTrue(peak(engine.render(200)) > 0)
        assertEquals(1L, engine.observedBeatEvents)
        engine.offer(audio(250, count = 3, beatAt = 220, beat = false), 250)
        assertEquals(3L, engine.observedBeatEvents)
        off(engine.render(620)) // Never schedule imagined missing events as a future backlog.
    }

    @Test fun multipleOnsetsAreRetainedAcrossRenderConflationAndSilentUpdates() {
        val engine = MusicVisualizationEngine()
        engine.offer(audio(0), 0)
        engine.offer(audio(100, count = 1, beatAt = 100, beat = true), 100)
        engine.offer(audio(200, count = 2, beatAt = 200, beat = true), 200)
        engine.offer(audio(250, amplitude = 0.0, intensity = 0.0, count = 2, beatAt = 200, silent = true), 250)
        assertTrue(peak(engine.render(280)) > 0)
        assertEquals(2L, engine.observedBeatEvents)
        off(engine.render(600))
    }

    @Test fun repeatedSnapshotsDoNotRetriggerOrRefreshStaleness() {
        val engine = MusicVisualizationEngine()
        val frame = audio(0, count = 1, beatAt = 0, beat = true)
        engine.offer(frame, 0)
        engine.offer(frame, 100)
        engine.offer(frame, 300)
        assertEquals(1L, engine.observedBeatEvents)
        off(engine.render(500))
    }

    @Test fun bandTransitionsAreContinuousAndDoNotRestartForUnchangedTargets() {
        val engine = engine(MusicVisualizationMode.BAND_INTENSITY)
        fun input(time: Long, amplitude: Double = 0.8) =
            audio(time, amplitude = amplitude, bass = 1.0, mid = 0.0, treble = 0.0)
        fun coverage(time: Long) = engine.render(time).copyChannels().sum() / 4095.0
        engine.offer(input(0), 0)
        assertEquals(8.0, coverage(30), 0.0001) // Half of a 16-channel target, at uniform intensity.
        engine.offer(input(40), 40)
        val full = coverage(60)
        assertEquals(16.0, full, 0.0001)
        engine.offer(input(70, 0.2), 70)
        assertEquals(full, coverage(70), 0.0)
        assertEquals(4.0, coverage(250), 0.0001)
    }

    @Test fun staleBandTargetsFadeAtTheirDeadlineEvenAfterSkippedRenders() {
        for (mode in listOf(MusicVisualizationMode.BAND_INTENSITY, MusicVisualizationMode.INVERTED_BAND_INTENSITY)) {
            val engine = engine(mode)
            engine.offer(audio(0), 0)
            val full = engine.render(60).copyChannels().sum()
            assertEquals(full, engine.render(450).copyChannels().sum())
            assertTrue(engine.render(540).copyChannels().sum() in 1 until full)
            off(engine.render(630))
            assertFalse(engine.needsRendering(630))
            val skipped = engine(mode)
            skipped.offer(audio(0), 0)
            off(skipped.render(1000))
        }
    }

    @Test fun staleAndRejectedInputAlsoFadeLongPulseConfigurationsSafely() {
        for (reject in listOf(false, true)) {
            val engine = MusicVisualizationEngine(MusicVisualizationConfig(pulseDecayMs = 1500))
            engine.offer(audio(0, count = 1, beatAt = 0, beat = true), 0)
            assertTrue(peak(engine.render(30)) > 0)
            if (reject) engine.offer(audio(100, valid = false), 100)
            off(engine.render(if (reject) 280 else 630))
        }
    }

    @Test fun switchingModesClearsPulseStateAndDoesNotReplayPreviousOnsets() {
        val engine = MusicVisualizationEngine()
        val old = audio(100, count = 1, beatAt = 100, beat = true)
        engine.offer(old, 100)
        assertTrue(peak(engine.render(130)) > 0)
        engine.setMode(MusicVisualizationMode.BAND_INTENSITY, 140)
        off(engine.render(140))
        assertFalse(engine.offer(old, 150))
        engine.offer(audio(160, count = 1, beatAt = 100), 160)
        assertTrue(peak(engine.render(220)) > 0)
        engine.setMode(MusicVisualizationMode.BEAT_TRIGGER, 230)
        engine.offer(audio(240, count = 1, beatAt = 100), 240)
        off(engine.render(270))
        engine.offer(audio(300, count = 2, beatAt = 300, beat = true), 300)
        assertTrue(peak(engine.render(330)) > 0)
        assertEquals(1L, engine.observedBeatEvents)
    }

    @Test fun playbackResetAndCounterRollbackClearStaleAnimation() {
        val engine = MusicVisualizationEngine()
        engine.offer(audio(100, count = 5, beatAt = 100, beat = true), 100)
        assertTrue(peak(engine.render(130)) > 0)
        engine.offer(audio(200, count = 0), 200)
        off(engine.render(230))
        assertEquals(0L, engine.observedBeatEvents)
        engine.offer(audio(300, count = 1, beatAt = 300, beat = true), 300)
        engine.reset(320)
        off(engine.render(330))
        assertFalse(engine.offer(audio(300, count = 1, beatAt = 300, beat = true), 340))
        assertEquals(0L, engine.observedBeatEvents)
    }

    @Test fun invalidNumbersBuffersAndTimestampsFailClosed() {
        val invalid = listOf(
            audio(100, amplitude = Double.NaN), audio(100, intensity = Double.POSITIVE_INFINITY),
            audio(100, DoubleArray(15) { -0.1 }), audio(100, DoubleArray(15) { 1.1 }),
            audio(100, DoubleArray(2)), audio(100, bass = Double.NaN), audio(100, mid = -1.0),
            audio(100, treble = Double.POSITIVE_INFINITY), audio(100, count = -1), audio(100, count = 1, beatAt = 200, beat = true)
        )
        for (input in invalid) {
            val engine = engine(MusicVisualizationMode.BAND_INTENSITY)
            engine.offer(audio(0), 0); engine.render(60)
            assertFalse(engine.offer(input, 100))
            off(engine.render(160))
        }
        val engine = engine(MusicVisualizationMode.BAND_INTENSITY)
        engine.offer(audio(0), 0); engine.render(60)
        assertFalse(engine.offer(audio(200), 100))
        off(engine.render(160))
        assertFalse(engine.offer(audio(150), 140)) // Backward clock.
        off(engine.render(-1))
    }

    @Test fun zeroEnergyCannotLightAReportedBeatAndConfigurationIsValidated() {
        val engine = MusicVisualizationEngine()
        engine.offer(audio(0, amplitude = 0.0, count = 1, beatAt = 0, beat = true), 0)
        off(engine.render(30))
        assertThrows(IllegalArgumentException::class.java) { MusicVisualizationConfig(attackMs = 0) }
        assertThrows(IllegalArgumentException::class.java) { MusicVisualizationConfig(staleAfterMs = 100) }
        assertThrows(IllegalArgumentException::class.java) { GlyphGeneratedPatterns.audioBandForChannel(36) }
    }

    @Test fun unchangedQuantizedFramesAreReusedAndReturnedFramesStayImmutable() {
        val engine = engine(MusicVisualizationMode.BAND_INTENSITY)
        engine.offer(audio(0), 0)
        val frame = engine.render(60)
        assertSame(frame, engine.render(70))
        val values = frame.copyChannels()
        values.fill(0)
        assertTrue(peak(frame) > 0)
        engine.reset(100)
        assertTrue(peak(frame) > 0)
    }

    @Test fun analysisAndRenderingRatesAreIndependentForTheSameHeldInformation() {
        for (mode in MusicVisualizationMode.entries) for (style in MusicAnimationStyle.entries) {
            var reference: List<List<Int>>? = null
            for (analysisRate in listOf(5, 10, 20)) for (renderRate in listOf(15, 30, 60)) {
                val engine = MusicVisualizationEngine().apply { configure(mode, style, 0) }
                val samples = mutableListOf<List<Int>>()
                val checkpoints = setOf(30, 60, 430, 460, 500, 890, 980, 1100)
                var nextRender = 0
                for (time in 0..1100) {
                    if (time % (1000 / analysisRate) == 0) {
                        val amplitude = when { time < 400 -> 0.2; time < 800 -> 0.8; else -> 0.0 }
                        engine.offer(audio(time.toLong(), amplitude = amplitude, count = if (time >= 400) 1 else 0,
                            beatAt = if (time >= 400) 400 else null, beat = time == 400,
                            silent = time >= 800), time.toLong())
                    }
                    if (time * renderRate >= nextRender * 1000) { engine.render(time.toLong()); nextRender++ }
                    if (time in checkpoints) samples += engine.render(time.toLong()).copyChannels().toList()
                }
                if (reference == null) reference = samples else assertEquals("$mode/$style analysis=$analysisRate render=$renderRate", reference, samples)
                assertEquals(1L, engine.observedBeatEvents)
            }
        }
    }

    @Test fun realPhase9CResultsDriveFramesWithoutChangingAnalysis() {
        val analysis = AudioAnalysisEngine()
        val visualizer = MusicVisualizationEngine()
        visualizer.offer(AudioAnalysisFixtures.process(analysis, 0, amplitude = 0.0), 0)
        val onset = AudioAnalysisFixtures.process(analysis, 100, amplitude = 0.5)
        assertTrue(onset.beatDetected)
        visualizer.offer(onset, 100)
        assertTrue(peak(visualizer.render(130)) > 0)
        for (time in 200..1000 step 100) visualizer.offer(AudioAnalysisFixtures.process(analysis, time.toLong()), time.toLong())
        assertEquals(1L, visualizer.observedBeatEvents)
        off(visualizer.render(1100))
    }
}
