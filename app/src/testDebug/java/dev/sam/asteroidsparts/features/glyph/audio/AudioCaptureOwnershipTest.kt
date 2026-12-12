package dev.sam.asteroidsparts.features.glyph.audio

import org.junit.Assert.*
import org.junit.Test

class AudioCaptureOwnershipTest {
    private val listener = object : AudioCaptureListener {
        override fun onWaveform(rms: Double, samplingRateMilliHz: Int) {}
        override fun onFft(peakMagnitude: Double, samplingRateMilliHz: Int) {}
        override fun onFailure(message: String) {}
    }
    private class Session(val failStart: Boolean = false, val failClose: Boolean = false) : AudioCaptureSession {
        var closes = 0
        override fun start(rateHz: Int, listener: AudioCaptureListener): AudioCaptureFormat {
            if (failStart) throw AudioCaptureException("start")
            return AudioCaptureFormat(512, rateHz * 1000, 48000000)
        }
        override fun close() { closes++; if (failClose) throw AudioCaptureException("close") }
    }
    private fun rejected(action: () -> Unit) {
        try { action(); fail("Expected rejection") } catch (_: AudioCaptureException) {}
    }

    @Test fun musicAndDiagnosticCannotOpenConcurrentNativeEffects() {
        for (first in AudioCaptureOwnership.Owner.entries) {
            val leases = AudioCaptureOwnership()
            val session = Session()
            val a = leases.session(first) { session }
            a.start(20, listener)
            val b = leases.session(AudioCaptureOwnership.Owner.entries.first { it != first }) {
                error("Busy lease must not construct a native effect")
            }
            rejected { b.start(10, listener) }
            b.close()
            assertEquals(first, leases.owner)
            a.close(); a.close()
            assertEquals(1, session.closes)
            assertNull(leases.owner)
            leases.session(first) { Session() }.apply { start(5, listener); close() }
        }
    }

    @Test fun partialInitializationFailureClosesBeforeLeaseCanBeReused() {
        val leases = AudioCaptureOwnership()
        val native = Session(failStart = true)
        val a = leases.session(AudioCaptureOwnership.Owner.MUSIC) { native }
        rejected { a.start(20, listener) }
        assertEquals(AudioCaptureOwnership.Owner.MUSIC, leases.owner)
        a.close()
        assertEquals(1, native.closes)
        assertNull(leases.owner)
    }

    @Test fun factoryFailureCanReleaseItsLeaseWithoutNativeSession() {
        val leases = AudioCaptureOwnership()
        val a = leases.session(AudioCaptureOwnership.Owner.MUSIC) { throw AudioCaptureException("factory") }
        rejected { a.start(20, listener) }
        a.close()
        assertNull(leases.owner)
    }

    @Test fun uncertainCleanupPreventsOpeningAnotherNativeEffect() {
        val leases = AudioCaptureOwnership()
        val a = leases.session(AudioCaptureOwnership.Owner.MUSIC) { Session(failClose = true) }
        a.start(20, listener)
        rejected { a.close() }
        val b = leases.session(AudioCaptureOwnership.Owner.DIAGNOSTICS) { error("Must stay closed") }
        rejected { b.start(10, listener) }
    }
}
