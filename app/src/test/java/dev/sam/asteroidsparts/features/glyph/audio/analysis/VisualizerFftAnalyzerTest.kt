package dev.sam.asteroidsparts.features.glyph.audio.analysis

import org.junit.Assert.*
import org.junit.Test

class VisualizerFftAnalyzerTest {
    @Test fun decodesSignedComplexBinsAndIndependentDcNyquist() {
        val fft = byteArrayOf(-64, -128, -3, 4, 0, 0, 0, 0)
        val spectrum = VisualizerFftAnalyzer()
        assertTrue(spectrum.analyze(fft, 8000.0))
        assertEquals(0.5, spectrum.dcMagnitude, 0.0)
        assertEquals(1.0, spectrum.nyquistMagnitude, 0.0)
        assertEquals(2.0 * 25 / (128 * 128), spectrum.midrangeEnergy, 1e-12)
        assertEquals(1.0, spectrum.trebleEnergy, 0.0)
        assertEquals(0.0, spectrum.bassEnergy, 0.0)
    }

    @Test fun mapsBinsToHzForDifferentSampleRatesAndCaptureSizes() {
        val spectrum = VisualizerFftAnalyzer()
        for (size in listOf(128, 256, 512, 1024, 2048, 4096)) for (rate in listOf(8000.0, 44100.0, 48000.0, 96000.0)) {
            assertTrue(spectrum.analyze(ByteArray(size), rate))
            assertEquals(0.0, spectrum.binFrequencyHz(0), 0.0)
            assertEquals(rate / size, spectrum.binFrequencyHz(1), 0.0)
            assertEquals(rate / 2, spectrum.binFrequencyHz(size / 2), 0.0)
        }
    }

    @Test fun definesFifteenLogarithmicBandsWithFixedMusicalEdges() {
        val spectrum = VisualizerFftAnalyzer()
        assertEquals(20.0, spectrum.bandLowerHz(0), 0.0)
        assertEquals(20000.0, spectrum.bandUpperHz(14), 1e-9)
        val ratio = spectrum.bandUpperHz(0) / spectrum.bandLowerHz(0)
        for (band in 0 until 15) {
            assertEquals(ratio, spectrum.bandUpperHz(band) / spectrum.bandLowerHz(band), 1e-12)
            assertEquals(band, spectrum.bandAtFrequency((spectrum.bandLowerHz(band) + spectrum.bandUpperHz(band)) / 2))
        }
        assertEquals(-1, spectrum.bandAtFrequency(0.0))
        assertEquals(-1, spectrum.bandAtFrequency(Double.NaN))
        assertEquals(-1, spectrum.bandAtFrequency(24000.0))
        assertEquals(14, spectrum.bandAtFrequency(20000.0))
    }

    @Test fun syntheticPcmBassMidAndTrebleHaveExpectedDftEnergy() {
        val spectrum = VisualizerFftAnalyzer()
        for ((bin, region) in listOf(1 to 0, 8 to 1, 48 to 2)) {
            val pcm = AudioAnalysisFixtures.waveform(128, bin, 0.5)
            assertTrue(spectrum.analyze(AudioAnalysisFixtures.dft(pcm), 16000.0))
            val powers = listOf(spectrum.bassEnergy, spectrum.midrangeEnergy, spectrum.trebleEnergy)
            assertEquals(0.125, powers[region], 0.01)
            powers.forEachIndexed { index, power -> if (index != region) assertEquals(0.0, power, 0.001) }
            assertEquals(0.5 / kotlin.math.sqrt(2.0), VisualizerFftAnalyzer.waveformRms(pcm), 0.003)
        }
    }

    @Test fun toneEnergyDoesNotDependOnNumberOfUnoccupiedBins() {
        val spectrum = VisualizerFftAnalyzer()
        for (size in listOf(128, 256, 512, 1024, 2048)) for (rate in listOf(32000.0, 48000.0, 96000.0)) {
            val bin = (3000 * size / rate).toInt()
            assertTrue(spectrum.analyze(AudioAnalysisFixtures.fft(size, bin), rate))
            assertEquals(3000.0, spectrum.binFrequencyHz(bin), 1e-9)
            assertEquals(0.125, spectrum.midrangeEnergy, 1e-12)
            assertEquals(0.0, spectrum.bassEnergy, 0.0)
        }
    }

    @Test fun includesNyquistAtTopBoundaryButExcludesDcAndUltrasonicBins() {
        val spectrum = VisualizerFftAnalyzer()
        val data = ByteArray(128).apply { this[0] = 100; this[1] = 64 }
        spectrum.analyze(data, 40000.0)
        assertEquals(0.25, spectrum.bandEnergy(14), 0.0)
        assertEquals(0.0, spectrum.bassEnergy, 0.0)
        spectrum.analyze(data, 48000.0)
        assertEquals(0.0, spectrum.trebleEnergy, 0.0)
        assertEquals(0.5, spectrum.nyquistMagnitude, 0.0)
    }

    @Test fun unresolvedLowBandsStayEmptyAndRepeatedAnalysisDoesNotAccumulate() {
        val spectrum = VisualizerFftAnalyzer()
        val tone = AudioAnalysisFixtures.fft(bin = 1)
        repeat(3) { spectrum.analyze(tone, 48000.0) }
        for (band in 0..2) assertEquals(0.0, spectrum.bandEnergy(band), 0.0)
        assertEquals(0.125, spectrum.bassEnergy, 0.0)
        tone.fill(0)
        assertEquals(0.125, spectrum.bassEnergy, 0.0) // No retained callback array.
        spectrum.analyze(tone, 48000.0)
        assertEquals(0.0, spectrum.bassEnergy, 0.0)
    }

    @Test fun invalidFormatsAreRejectedWithClearedEnergy() {
        val spectrum = VisualizerFftAnalyzer()
        for (size in listOf(0, 1, 3, 500, 8192)) {
            spectrum.analyze(AudioAnalysisFixtures.fft(), 48000.0)
            assertFalse(spectrum.analyze(ByteArray(size), 48000.0))
            assertEquals(0.0, spectrum.bassEnergy, 0.0)
        }
        for (rate in listOf(0.0, -48000.0, Double.NaN, Double.POSITIVE_INFINITY, 48000000.0)) {
            assertFalse(spectrum.analyze(ByteArray(512), rate))
        }
    }
}
