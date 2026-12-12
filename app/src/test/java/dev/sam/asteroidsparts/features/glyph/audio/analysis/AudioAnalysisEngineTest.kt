package dev.sam.asteroidsparts.features.glyph.audio.analysis

import org.junit.Assert.*
import org.junit.Test

class AudioAnalysisEngineTest {
    private fun process(engine: AudioAnalysisEngine, time: Long, amplitude: Double = 0.5, bin: Int = 2) =
        AudioAnalysisFixtures.process(engine, time, amplitude, bin)

    @Test fun silenceProducesZeroLevelsWithoutBeatsOrGainGrowth() {
        val engine = AudioAnalysisEngine()
        for (time in 0..5000 step 100) {
            val frame = process(engine, time.toLong(), 0.0)
            assertTrue(frame.validInput && frame.silent)
            assertEquals(0.0, frame.normalizedAmplitude, 0.0)
            assertEquals(1.0, frame.normalizationGain, 0.0)
            assertEquals(0L, frame.beatCount)
            for (band in 0 until 15) assertEquals(0.0, frame.bandLevel(band), 0.0)
        }
    }

    @Test fun separatesBassMidAndTrebleAndBoundsAllLevels() {
        for ((bin, region) in listOf(2 to 0, 16 to 1, 64 to 2)) {
            val engine = AudioAnalysisEngine()
            var frame = process(engine, 0, bin = bin)
            for (time in 100..3000 step 100) frame = process(engine, time.toLong(), bin = bin)
            val energies = listOf(frame.bassEnergy, frame.midrangeEnergy, frame.trebleEnergy)
            energies.forEachIndexed { index, energy -> assertEquals(if (index == region) 0.125 else 0.0, energy, 1e-9) }
            assertTrue(frame.normalizedAmplitude in 0.0..1.0)
            assertTrue(frame.smoothedIntensity in 0.0..1.0)
            assertTrue((0 until 15).any { frame.bandLevel(it) > 0 })
            for (band in 0 until 15) assertTrue(frame.bandLevel(band) in 0.0..1.0)
        }
    }

    @Test fun sustainedSoundAndAdaptiveGainNeverCreatePeriodicBeats() {
        val engine = AudioAnalysisEngine()
        process(engine, 0, 0.0)
        assertTrue(process(engine, 100, 0.08).beatDetected)
        for (time in 200..10000 step 100) assertFalse(process(engine, time.toLong(), 0.08).beatDetected)
        assertEquals(1L, engine.frame.beatCount)
        assertTrue(engine.frame.normalizationGain > 2)
    }

    @Test fun minimumBeatIntervalRejectsCloselySpacedTransient() {
        val engine = AudioAnalysisEngine(AudioAnalysisConfig(minimumBeatIntervalMs = 500))
        process(engine, 0, 0.0)
        assertTrue(process(engine, 100).beatDetected)
        process(engine, 200, 0.0)
        assertFalse(process(engine, 300).beatDetected)
        process(engine, 400, 0.0)
        assertTrue(process(engine, 600).beatDetected)
        assertEquals(2L, engine.frame.beatCount)
    }

    @Test fun spectralChangeCanDetectAnOnsetWithoutBass() {
        val engine = AudioAnalysisEngine()
        assertFalse(process(engine, 0, bin = 16).beatDetected) // First sound only primes history.
        assertTrue(process(engine, 100, bin = 64).beatDetected)
        assertEquals(0.0, engine.frame.bassEnergy, 0.0)
        assertFalse(process(engine, 200, bin = 64).beatDetected)
    }

    @Test fun realPulseTrainsAreDetectedAtAllThreeCaptureRates() {
        for (rate in listOf(5, 10, 20)) {
            val engine = AudioAnalysisEngine()
            process(engine, 0, 0.0)
            for (time in 1000 / rate..9000 step 1000 / rate) {
                val pulse = time >= 1000 && time % 1000 < 200
                process(engine, time.toLong(), if (pulse) 0.5 else 0.0)
            }
            assertEquals("capture rate $rate", 9L, engine.frame.beatCount)
        }
    }

    @Test fun denseRealOnsetsDoNotPermanentlyRaiseThresholdAboveDetectableFlux() {
        val engine = AudioAnalysisEngine()
        process(engine, 0, 0.0)
        for (time in 200..8000 step 200) process(engine, time.toLong(), if (time % 400 == 200) 0.6 else 0.0)
        assertEquals(20L, engine.frame.beatCount)
    }

    @Test fun intensityDecayUsesElapsedTimeAtAllCaptureRates() {
        val values = mutableListOf<Double>()
        for (rate in listOf(5, 10, 20)) {
            val engine = AudioAnalysisEngine()
            process(engine, 0)
            for (time in 1000 / rate..1000 step 1000 / rate) process(engine, time.toLong())
            val peak = engine.frame.smoothedIntensity
            for (time in 1000 + 1000 / rate..2000 step 1000 / rate) process(engine, time.toLong(), 0.0)
            values += engine.frame.smoothedIntensity / peak
        }
        values.forEach { assertEquals(kotlin.math.exp(-1000.0 / 350), it, 1e-12) }
    }

    @Test fun staleWaveformOrInvalidDataClearsStateAndFreshInputRecovers() {
        val engine = AudioAnalysisEngine()
        process(engine, 0)
        val stale = engine.processFft(AudioAnalysisFixtures.fft(), 48000.0, 600)
        assertFalse(stale.validInput)
        assertEquals(0.0, stale.smoothedIntensity, 0.0)
        assertTrue(process(engine, 700).validInput)
        assertFalse(engine.acceptWaveform(ByteArray(3), 48000.0, 800))
        assertFalse(engine.frame.validInput)
        assertFalse(engine.acceptWaveform(ByteArray(512), Double.NaN, 900))
        assertTrue(process(engine, 1000).validInput)
        assertFalse(engine.processFft(ByteArray(3), 48000.0, 1000).validInput)
        assertTrue(process(engine, 1100).validInput)
    }

    @Test fun formatChangesAndLongGapsResetGainAndBeatHistory() {
        val engine = AudioAnalysisEngine()
        process(engine, 0, 0.0)
        process(engine, 100)
        assertEquals(1L, engine.frame.beatCount)
        val changed = AudioAnalysisFixtures.process(engine, 200, size = 1024, rate = 44100.0)
        assertEquals(0L, changed.beatCount)
        assertEquals(1.0, changed.normalizationGain, 0.0)
        assertTrue(changed.validInput)
        val afterGap = AudioAnalysisFixtures.process(engine, 4000, size = 1024, rate = 44100.0)
        assertEquals(0L, afterGap.beatCount)
        assertFalse(afterGap.beatDetected)
    }

    @Test fun backwardTimeAndMismatchedFormatsCannotLeakOldLevels() {
        val engine = AudioAnalysisEngine()
        process(engine, 1000)
        assertFalse(engine.acceptWaveform(AudioAnalysisFixtures.waveform(), 48000.0, 900))
        assertEquals(0.0, engine.frame.normalizedAmplitude, 0.0)
        process(engine, 1100)
        assertFalse(engine.processFft(ByteArray(1024), 48000.0, 1100).validInput)
        process(engine, 1200)
        assertFalse(engine.processFft(ByteArray(512), 44100.0, 1200).validInput)
        assertTrue(process(engine, 1300).validInput)
    }

    @Test fun resetClearsEventsAndPreviouslyReturnedFramesStayStable() {
        val engine = AudioAnalysisEngine()
        process(engine, 0, 0.0)
        val old = process(engine, 100)
        assertTrue(old.beatDetected)
        val level = old.bandLevel(4)
        engine.reset()
        assertTrue(engine.frame.silent)
        assertFalse(engine.frame.validInput)
        assertEquals(0L, engine.frame.beatCount)
        process(engine, 200, 0.0)
        assertEquals(1L, old.beatCount)
        assertEquals(level, old.bandLevel(4), 0.0)
        assertTrue(process(engine, 300).beatDetected)
    }

    @Test fun fullScaleClippingRemainsFiniteAndDoesNotThrow() {
        val engine = AudioAnalysisEngine()
        val waveform = ByteArray(512) { if (it % 2 == 0) 0 else 255.toByte() }
        assertTrue(engine.acceptWaveform(waveform, 8000.0, 0))
        val frame = engine.processFft(ByteArray(512) { -128 }, 8000.0, 0)
        assertTrue(frame.clipped)
        assertTrue(frame.normalizedAmplitude in 0.0..1.0)
        assertTrue(frame.smoothedIntensity.isFinite())
        for (band in 0 until 15) assertTrue(frame.bandLevel(band) in 0.0..1.0)
    }

    @Test fun bandDecayIsAlsoIndependentOfCaptureRate() {
        for (rate in listOf(5, 10, 20)) {
            val engine = AudioAnalysisEngine()
            process(engine, 0)
            val band = VisualizerFftAnalyzer().bandAtFrequency(187.5)
            for (time in 1000 / rate..1000 step 1000 / rate) process(engine, time.toLong())
            val peak = engine.frame.bandLevel(band)
            for (time in 1000 + 1000 / rate..2000 step 1000 / rate) process(engine, time.toLong(), 0.0)
            assertEquals(kotlin.math.exp(-1000.0 / 350), engine.frame.bandLevel(band) / peak, 1e-12)
        }
    }
}
