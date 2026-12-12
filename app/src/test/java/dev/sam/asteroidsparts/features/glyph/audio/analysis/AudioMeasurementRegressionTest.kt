package dev.sam.asteroidsparts.features.glyph.audio.analysis

import org.junit.Assert.*
import org.junit.Test

class AudioMeasurementRegressionTest {
    private fun quiet(engine: AudioAnalysisEngine, time: Long, coefficient: Int = 1): AudioAnalysisFrame {
        engine.acceptWaveform(AudioAnalysisFixtures.waveform(bin = 16, amplitude = 0.0144), 48000.0, time)
        return engine.processFft(ByteArray(512).apply { this[32] = coefficient.toByte() }, 48000.0, time)
    }

    @Test fun measuredQuietRangeOpensOnlyAfterStableSpectralConfirmation() {
        val engine = AudioAnalysisEngine()
        val first = quiet(engine, 0)
        assertTrue(first.rmsAmplitude in 0.010..0.0115)
        assertTrue(first.silent)
        assertEquals(0.0, first.normalizedAmplitude, 0.0)
        assertTrue(quiet(engine, 100).silent)
        val admitted = quiet(engine, 200)
        assertFalse(admitted.silent)
        assertTrue(admitted.normalizedAmplitude > 0)
        assertEquals(0.0001220703125, admitted.midrangeEnergy, 1e-12)
    }

    @Test fun quietAdmissionWorksAtEveryCaptureRate() {
        for (rate in listOf(5, 10, 20)) {
            val engine = AudioAnalysisEngine()
            for (time in 0..1000 step 1000 / rate) quiet(engine, time.toLong())
            assertFalse("rate $rate", engine.frame.silent)
            assertTrue(engine.frame.normalizedAmplitude > 0)
        }
    }

    @Test fun absentOrDiffuseSpectrumCannotOpenNearNoiseWaveform() {
        for (diffuse in listOf(false, true)) {
            val engine = AudioAnalysisEngine()
            for (time in 0..2000 step 100) {
                engine.acceptWaveform(AudioAnalysisFixtures.waveform(bin = 16, amplitude = 0.0144), 48000.0, time.toLong())
                val fft = ByteArray(512)
                if (diffuse) for (bin in listOf(1, 2, 3, 5, 9, 16, 32, 64, 128, 200)) fft[2 * bin] = 1
                val frame = engine.processFft(fft, 48000.0, time.toLong())
                assertTrue(frame.silent)
                assertEquals(0.0, frame.normalizedAmplitude, 0.0)
                assertEquals(1.0, frame.normalizationGain, 0.0)
                assertEquals(0L, frame.beatCount)
            }
        }
    }

    @Test fun spectralEnergyAloneCannotProduceSoundOrBeatsAtZeroRms() {
        val engine = AudioAnalysisEngine()
        for (time in 0..2000 step 100) {
            engine.acceptWaveform(ByteArray(512) { 128.toByte() }, 48000.0, time.toLong())
            val frame = engine.processFft(AudioAnalysisFixtures.fft(amplitude = 0.5), 48000.0, time.toLong())
            assertTrue(frame.silent)
            assertEquals(0.0, frame.normalizedAmplitude, 0.0)
            assertFalse(frame.beatDetected)
        }
    }

    @Test fun quietSustainedToneRejectsCoefficientPhaseAndQuantizationJitter() {
        val engine = AudioAnalysisEngine()
        AudioAnalysisFixtures.process(engine, 0, amplitude = 0.0)
        for (time in 100..400 step 100) quiet(engine, time.toLong())
        val events = engine.frame.beatCount
        assertEquals(1L, events)
        for (time in 500..5000 step 100) {
            engine.acceptWaveform(AudioAnalysisFixtures.waveform(bin = 16, amplitude = 0.0144), 48000.0, time.toLong())
            // The same tiny tone can alternate between 1 and sqrt(2) coefficient magnitude.
            val fft = ByteArray(512).apply { this[32] = 1; this[33] = if (time % 200 == 0) 1 else 0 }
            assertFalse(engine.processFft(fft, 48000.0, time.toLong()).beatDetected)
        }
        assertEquals(events, engine.frame.beatCount)
    }

    @Test fun quietRealPulsesAreDetectedButSilentGapsNeverCreateEvents() {
        for (rate in listOf(5, 10, 20)) {
            val engine = AudioAnalysisEngine()
            for (time in 0..6000 step 1000 / rate) {
                val pulse = time >= 1000 && time < 6000 && time % 1000 < 250
                val frame = if (pulse) quiet(engine, time.toLong())
                    else AudioAnalysisFixtures.process(engine, time.toLong(), amplitude = 0.0)
                if (!pulse) assertFalse(frame.beatDetected)
                if (frame.beatDetected) assertTrue(frame.rmsAmplitude >= 0.009)
            }
            assertEquals("rate $rate", 5L, engine.frame.beatCount)
        }
    }

    @Test fun aWaveformIsConsumedOnlyOnceAndDeliverySkewIsReported() {
        val engine = AudioAnalysisEngine()
        engine.acceptWaveform(AudioAnalysisFixtures.waveform(), 48000.0, 100)
        val first = engine.processFft(AudioAnalysisFixtures.fft(), 48000.0, 105)
        assertTrue(first.validInput)
        assertEquals(5L, first.deliverySkewMs)
        val duplicate = engine.processFft(AudioAnalysisFixtures.fft(bin = 16), 48000.0, 106)
        assertFalse(duplicate.validInput)
        assertFalse(duplicate.beatDetected)
        assertEquals(first.beatCount, duplicate.beatCount)
        assertEquals(first.normalizationGain, duplicate.normalizationGain, 0.0)
        assertTrue(AudioAnalysisFixtures.process(engine, 200).validInput)
    }

    @Test fun delayedOrReversedPairsCannotTrainGainOrCreateBeats() {
        val engine = AudioAnalysisEngine()
        engine.acceptWaveform(AudioAnalysisFixtures.waveform(), 48000.0, 0)
        val late = engine.processFft(AudioAnalysisFixtures.fft(), 48000.0, 100)
        assertFalse(late.validInput)
        assertEquals(100L, late.deliverySkewMs)
        assertEquals(1.0, late.normalizationGain, 0.0)
        assertFalse(engine.processFft(AudioAnalysisFixtures.fft(), 48000.0, 110).validInput)
        assertTrue(AudioAnalysisFixtures.process(engine, 200).validInput)
    }

    @Test fun quietConfirmationCannotSpanAFormatReset() {
        val engine = AudioAnalysisEngine()
        quiet(engine, 0); quiet(engine, 100)
        engine.reset()
        assertTrue(quiet(engine, 200).silent)
        assertTrue(quiet(engine, 300).silent)
        assertFalse(quiet(engine, 400).silent)
    }
}
