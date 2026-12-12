package dev.sam.asteroidsparts.features.glyph.audio.analysis

import kotlin.math.exp
import org.junit.Assert.*
import org.junit.Test

class AudioDynamicsTest {
    @Test fun attackAndReleaseUseIndependentElapsedTimeConstants() {
        val smoother = AudioTimeSmoother(40.0, 350.0)
        smoother.update(0.0, 0)
        assertEquals(1 - exp(-1.0), smoother.update(1.0, 40), 1e-12)
        val peak = smoother.value
        assertEquals(peak * exp(-1.0), smoother.update(0.0, 390), 1e-12)
    }

    @Test fun heldStepResponsesAreIdenticalAtFiveTenAndTwentyHz() {
        val peaks = mutableListOf<Double>()
        val tails = mutableListOf<Double>()
        for (rate in listOf(5, 10, 20)) {
            val smoother = AudioTimeSmoother(400.0, 1200.0)
            smoother.update(0.0, 0)
            for (time in 1000 / rate..1000 step 1000 / rate) smoother.update(1.0, time.toLong())
            peaks += smoother.value
            for (time in 1000 + 1000 / rate..2000 step 1000 / rate) smoother.update(0.0, time.toLong())
            tails += smoother.value
        }
        peaks.forEach { assertEquals(1 - exp(-2.5), it, 1e-12) }
        tails.forEach { assertEquals(peaks.first() * exp(-1000.0 / 1200), it, 1e-12) }
    }

    @Test fun duplicateTimestampsDoNotAdvanceAndInvalidTargetsAreRejected() {
        val smoother = AudioTimeSmoother(40.0, 350.0)
        smoother.update(0.0, 10)
        assertEquals(0.0, smoother.update(1.0, 10), 0.0)
        assertThrows(IllegalArgumentException::class.java) { smoother.update(1.0, 9) }
        assertThrows(IllegalArgumentException::class.java) { smoother.update(Double.NaN, 20) }
    }

    @Test fun normalizationAdaptsQuietAndLoudMusicWithBoundedGain() {
        fun settled(rms: Double): AudioAmplitudeNormalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig()).also { normalizer ->
            for (time in 0..10000 step 100) normalizer.update(rms, time.toLong())
        }
        val quiet = settled(0.08)
        val loud = settled(0.7)
        assertTrue(quiet.amplitude > 0.5)
        assertEquals(quiet.amplitude, loud.amplitude, 0.1)
        assertTrue(quiet.gain <= 8.0 && loud.gain >= 0.5)
    }

    @Test fun gainChangesGraduallyAndNoiseCannotTrainAmplification() {
        val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
        for (time in 0..5000 step 100) normalizer.update(0.005, time.toLong())
        assertTrue(normalizer.silent)
        assertEquals(1.0, normalizer.gain, 0.0)
        assertEquals(0.0, normalizer.amplitude, 0.0)
        normalizer.update(0.08, 5050)
        assertTrue(normalizer.gain < 1.3)
        assertTrue(normalizer.amplitude < 0.1)
    }

    @Test fun silenceUsesHysteresisAndAHoldTime() {
        val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
        normalizer.update(0.02, 0)
        assertFalse(normalizer.silent)
        normalizer.update(0.007, 100)
        normalizer.update(0.007, 300)
        assertFalse(normalizer.silent)
        normalizer.update(0.007, 400)
        assertTrue(normalizer.silent)
        normalizer.update(0.01, 500)
        assertTrue(normalizer.silent)
        normalizer.update(0.02, 600)
        assertFalse(normalizer.silent)
    }

    @Test fun clippingRemainsFiniteAndResetClearsLearnedGain() {
        val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
        for (time in 0..5000 step 100) normalizer.update(0.08, time.toLong())
        normalizer.update(1.0, 5100)
        assertTrue(normalizer.amplitude in 0.0..1.0)
        normalizer.reset()
        assertEquals(1.0, normalizer.gain, 0.0)
        assertEquals(0.0, normalizer.amplitude, 0.0)
        assertTrue(normalizer.silent)
    }

    @Test fun silenceRequiresAnUninterruptedQuietInterval() {
        val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
        normalizer.update(0.02, 0)
        normalizer.update(0.007, 100)
        normalizer.update(0.01, 300, quietSpectrumConfirmed = true) // Spectrally corroborated quiet audio interrupts the timer.
        normalizer.update(0.007, 500)
        assertFalse(normalizer.silent)
        normalizer.update(0.007, 750)
        assertTrue(normalizer.silent)
    }

    @Test fun adaptiveNormalizationRemainsComparableAcrossCaptureRates() {
        val amplitudes = mutableListOf<Double>()
        for (rate in listOf(5, 10, 20)) {
            val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
            for (time in 0..4000 step 1000 / rate) normalizer.update(if (time < 2000) 0.08 else 0.7, time.toLong())
            amplitudes += normalizer.amplitude
        }
        amplitudes.forEach { assertEquals(amplitudes.first(), it, 0.02) }
    }

    @Test fun invalidTuningIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { AudioAnalysisConfig(attackMs = 0.0) }
        assertThrows(IllegalArgumentException::class.java) { AudioAnalysisConfig(releaseMs = Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { AudioAnalysisConfig(maximumGain = Double.POSITIVE_INFINITY) }
        assertThrows(IllegalArgumentException::class.java) { AudioAnalysisConfig(minimumBeatIntervalMs = -1) }
    }

    @Test fun gainIsHeldThroughShortGapsAndRelaxesSlowlyDuringLongSilence() {
        val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
        for (time in 0..5000 step 100) normalizer.update(0.08, time.toLong())
        val learned = normalizer.gain
        for (time in 5100..6000 step 100) normalizer.update(0.0, time.toLong())
        assertEquals(learned, normalizer.gain, 1e-12)
        normalizer.update(0.0, 6500)
        assertEquals(1 + (learned - 1) * exp(-500.0 / 3000), normalizer.gain, 1e-12)
        assertEquals(0.0, normalizer.amplitude, 0.0)
        for (time in 6600..30000 step 100) normalizer.update(0.0, time.toLong())
        assertTrue(normalizer.gain < 1.01)
    }

    @Test fun returningMusicKeepsItsGainInsteadOfRestartingAtUnity() {
        val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
        for (time in 0..5000 step 100) normalizer.update(0.08, time.toLong())
        val learned = normalizer.gain
        normalizer.update(0.0, 5200)
        normalizer.update(0.08, 5500)
        assertTrue(normalizer.gain >= learned)
        assertTrue(normalizer.amplitude > 0.5)
    }

    @Test fun aDelayedQuietCallbackStillHonorsTheWholeGainHoldInterval() {
        val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
        for (time in 0..5000 step 100) normalizer.update(0.08, time.toLong())
        val learned = normalizer.gain
        normalizer.update(0.0, 6500) // The first observed gap spans both hold and recovery.
        assertEquals(1 + (learned - 1) * exp(-500.0 / 3000), normalizer.gain, 1e-12)
    }

    @Test fun quietAudioNeedsSpectralSupportButNoiseNeverLearnsGain() {
        val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
        for (time in 0..1000 step 100) normalizer.update(0.0108, time.toLong())
        assertTrue(normalizer.silent)
        assertEquals(1.0, normalizer.gain, 0.0)
        normalizer.update(0.0108, 1100, quietSpectrumConfirmed = true)
        assertFalse(normalizer.silent)
        assertTrue(normalizer.amplitude > 0)
    }

    @Test fun gainHoldAndDecayHaveTheSameWallClockBehaviorAtAllCaptureRates() {
        val gains = mutableListOf<Double>()
        for (rate in listOf(5, 10, 20)) {
            val normalizer = AudioAmplitudeNormalizer(AudioAnalysisConfig())
            for (time in 0..4000 step 1000 / rate) normalizer.update(0.08, time.toLong())
            val initial = normalizer.gain
            for (time in 4000 + 1000 / rate..7000 step 1000 / rate) normalizer.update(0.0, time.toLong())
            gains += (normalizer.gain - 1) / (initial - 1)
        }
        gains.forEach { assertEquals(exp(-2000.0 / 3000), it, 1e-12) }
    }
}
