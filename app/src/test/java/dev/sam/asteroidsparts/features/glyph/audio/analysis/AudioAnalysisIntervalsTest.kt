package dev.sam.asteroidsparts.features.glyph.audio.analysis

import org.junit.Assert.*
import org.junit.Test

class AudioAnalysisIntervalsTest {
    @Test fun intervalRetainsOnsetsAndPeakEvenWhenLastRmsIsZero() {
        val engine = AudioAnalysisEngine()
        val intervals = AudioAnalysisIntervals()
        intervals.reset(0)
        for (time in 0..1900 step 100) {
            val sounding = time == 500 || time == 1500
            val frame = AudioAnalysisFixtures.process(engine, time.toLong(), amplitude = if (sounding) 0.5 else 0.0)
            intervals.recordWaveform(frame.rmsAmplitude)
            intervals.recordFrame(frame)
        }
        val report = requireNotNull(intervals.take(2000))
        assertEquals(0.0, report.lastRms, 0.0)
        assertTrue(report.peakRms > 0.3)
        assertEquals(2L, report.beatEvents)
        assertTrue(requireNotNull(report.minimumBeatRms) > 0.3)
        assertEquals(20L, report.waveformCount)
        assertEquals(20L, report.validFrames)
        assertTrue(report.meanBassEnergy > 0)
        assertEquals(4, report.dominantPeakBand)
        assertEquals(0L, report.maximumDeliverySkewMs)
    }

    @Test fun reportingIsRateLimitedAndShutdownFlushesOnlyOnePartialInterval() {
        val engine = AudioAnalysisEngine()
        val intervals = AudioAnalysisIntervals()
        intervals.reset(100)
        val frame = AudioAnalysisFixtures.process(engine, 100)
        intervals.recordWaveform(frame.rmsAmplitude); intervals.recordFrame(frame)
        assertNull(intervals.take(2000))
        assertNotNull(intervals.take(2100))
        assertNull(intervals.take(2100, flush = true))
        intervals.recordWaveform(0.0)
        val partial = requireNotNull(intervals.take(2200, flush = true))
        assertEquals(100L, partial.durationMs)
        assertNull(partial.lastGain)
        assertEquals(0.0, partial.peakRms, 0.0)
        assertNull(intervals.take(2200, flush = true))
    }

    @Test fun invalidPairsAreCountedButDoNotDuplicateEventsOrLoseWaveformPeaks() {
        val engine = AudioAnalysisEngine()
        val intervals = AudioAnalysisIntervals()
        intervals.reset(0)
        engine.acceptWaveform(AudioAnalysisFixtures.waveform(), 48000.0, 0)
        intervals.recordWaveform(engine.waveformRms)
        intervals.recordFrame(engine.processFft(AudioAnalysisFixtures.fft(), 48000.0, 100))
        val summary = requireNotNull(intervals.take(2000))
        assertEquals(1L, summary.rejectedFrames)
        assertEquals(0L, summary.validFrames)
        assertTrue(summary.peakRms > 0)
        assertEquals(0L, summary.beatEvents)
        assertEquals(100L, summary.maximumDeliverySkewMs)
    }

    @Test fun resetCannotCarryPreviousSessionEnergyOrBeatsIntoNewReport() {
        val engine = AudioAnalysisEngine()
        val intervals = AudioAnalysisIntervals()
        intervals.recordFrame(AudioAnalysisFixtures.process(engine, 0))
        intervals.reset(1000)
        intervals.recordWaveform(0.0)
        intervals.recordFrame(AudioAnalysisFixtures.process(engine, 1000, amplitude = 0.0))
        val summary = requireNotNull(intervals.take(3000))
        assertEquals(0.0, summary.peakRms, 0.0)
        assertEquals(0L, summary.beatEvents)
        assertEquals(-1, summary.dominantPeakBand)
        assertEquals(0.0, summary.meanBassEnergy, 0.0)
    }
}
