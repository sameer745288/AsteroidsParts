package dev.sam.asteroidsparts.features.glyph.audio

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AudioCaptureMetricsTest {
    @Test fun silenceIsUnsignedMidpointInsteadOfSignedZero() {
        assertEquals(0.0, AudioCaptureMetrics.waveformRms(ByteArray(512) { 128.toByte() }), 0.0)
        assertEquals(1.0, AudioCaptureMetrics.waveformRms(ByteArray(512)), 0.0)
    }

    @Test fun rmsUsesAllSamplesAndUnsignedByteConversion() {
        val expected = sqrt((1.0 + (127.0 / 128) * (127.0 / 128)) / 3)
        assertEquals(expected, AudioCaptureMetrics.waveformRms(byteArrayOf(0, 128.toByte(), 255.toByte())), 1e-12)
    }

    @Test fun fftDecodesSignedRealAndImaginaryPairs() {
        assertEquals(5.0, AudioCaptureMetrics.fftPeakMagnitude(byteArrayOf(0, 0, -3, 4)), 0.0)
        assertEquals(sqrt(2.0) * 128, AudioCaptureMetrics.fftPeakMagnitude(byteArrayOf(0, 0, -128, -128)), 1e-12)
    }

    @Test fun fftDcAndNyquistAreIndependentRealBins() {
        assertEquals(128.0, AudioCaptureMetrics.fftPeakMagnitude(byteArrayOf(-128, 127, 0, 0)), 0.0)
        assertEquals(127.0, AudioCaptureMetrics.fftPeakMagnitude(byteArrayOf(3, -127, 0, 0)), 0.0)
        assertEquals(0.0, AudioCaptureMetrics.fftPeakMagnitude(ByteArray(512)), 0.0)
    }

    @Test fun malformedBuffersAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { AudioCaptureMetrics.waveformRms(byteArrayOf()) }
        assertThrows(IllegalArgumentException::class.java) { AudioCaptureMetrics.fftPeakMagnitude(byteArrayOf()) }
        assertThrows(IllegalArgumentException::class.java) { AudioCaptureMetrics.fftPeakMagnitude(byteArrayOf(1, 2, 3)) }
    }
}
