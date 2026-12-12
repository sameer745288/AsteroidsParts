package dev.sam.asteroidsparts.features.glyph.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCaptureProbeTest {
    private val active = AudioProbeEnvironment(true, true, true, true)

    private class FakeSession : AudioCaptureSession {
        lateinit var listener: AudioCaptureListener
        var closed = 0
        var rate = 0
        var startFailure: RuntimeException? = null
        var closeFailure = false
        override fun start(rateHz: Int, listener: AudioCaptureListener): AudioCaptureFormat {
            this.listener = listener
            rate = rateHz
            startFailure?.let { throw it }
            return AudioCaptureFormat(512, rateHz * 1000, 48_000_000)
        }
        override fun close() {
            closed++
            if (closeFailure) throw IllegalStateException("cleanup")
        }
    }

    private class Harness {
        val sessions = mutableListOf<FakeSession>()
        var configure: (FakeSession) -> Unit = {}
        val probe = AudioCaptureProbe({ FakeSession().also { configure(it); sessions += it } }, {}, { 0L })
        val last get() = sessions.last()
    }

    @Test fun doesNotAllocateUntilExplicitStartWithPermissionAndMusic() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        assertTrue(h.sessions.isEmpty())
        h.probe.updateEnvironment(active.copy(permissionGranted = false))
        h.probe.start()
        assertEquals(AudioProbeStatus.PERMISSION_REQUIRED, h.probe.snapshot.status)
        assertFalse(h.probe.requested)
        assertTrue(h.sessions.isEmpty())
    }

    @Test fun defaultsToTenHzAndReportsBothStreamsWithoutKeepingBuffers() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        h.probe.start()
        h.probe.start()
        assertEquals(1, h.sessions.size)
        assertEquals(10, h.last.rate)
        h.last.listener.onWaveform(0.25, 48_000_000)
        h.last.listener.onFft(12.5, 44_100_000)
        assertEquals(0.25, h.probe.snapshot.rms, 0.0)
        assertEquals(12.5, h.probe.snapshot.fftPeak, 0.0)
        assertEquals(1L, h.probe.snapshot.waveformCallbacks)
        assertEquals(1L, h.probe.snapshot.fftCallbacks)
        assertEquals(48_000_000, h.probe.snapshot.waveformSamplingRateMilliHz)
        assertEquals(44_100_000, h.probe.snapshot.fftSamplingRateMilliHz)
    }

    @Test fun waitsWithoutCapturingAndReleasesOnPlayerPause() {
        val h = Harness()
        h.probe.updateEnvironment(active.copy(musicActive = false))
        h.probe.start(20)
        assertEquals(AudioProbeStatus.WAITING_FOR_MUSIC, h.probe.snapshot.status)
        assertTrue(h.sessions.isEmpty())
        h.probe.updateEnvironment(active)
        assertEquals(20, h.last.rate)
        val old = h.last
        old.listener.onWaveform(0.5, 48_000_000)
        h.probe.updateEnvironment(active.copy(musicActive = false))
        assertEquals(1, old.closed)
        assertEquals(0.0, h.probe.snapshot.rms, 0.0)
        assertTrue(h.probe.requested)
        h.probe.updateEnvironment(active)
        assertEquals(2, h.sessions.size)
        assertEquals(AudioProbeStatus.CAPTURING, h.probe.snapshot.status)
    }

    @Test fun policyBlockReleasesAndRestoresOnlyWhileRequested() {
        val h = Harness()
        h.probe.updateEnvironment(active.copy(policyAllowed = false))
        h.probe.start()
        assertEquals(AudioProbeStatus.BLOCKED, h.probe.snapshot.status)
        assertTrue(h.sessions.isEmpty())
        h.probe.updateEnvironment(active)
        val old = h.last
        h.probe.updateEnvironment(active.copy(policyAllowed = false))
        assertEquals(1, old.closed)
        h.probe.stop()
        h.probe.updateEnvironment(active)
        assertEquals(1, h.sessions.size)
        assertEquals(AudioProbeStatus.STOPPED, h.probe.snapshot.status)
    }

    @Test fun leavingActivityDoesNotRestartCaptureOnReturn() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        h.probe.start()
        h.probe.updateEnvironment(active.copy(foreground = false))
        assertEquals(1, h.last.closed)
        h.probe.updateEnvironment(active)
        assertFalse(h.probe.requested)
        assertEquals(1, h.sessions.size)
        assertEquals(AudioProbeStatus.STOPPED, h.probe.snapshot.status)
    }

    @Test fun permissionLossReleasesAndRequiresAnotherExplicitStart() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        h.probe.start()
        h.probe.updateEnvironment(active.copy(permissionGranted = false))
        assertEquals(1, h.last.closed)
        assertEquals(AudioProbeStatus.PERMISSION_REQUIRED, h.probe.snapshot.status)
        h.probe.updateEnvironment(active)
        assertEquals(1, h.sessions.size)
        assertEquals(AudioProbeStatus.PERMISSION_REQUIRED, h.probe.snapshot.status)
    }

    @Test fun lateCallbacksCannotChangeStoppedOrReplacementSession() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        h.probe.start()
        val old = h.last
        h.probe.stop()
        h.probe.stop()
        old.listener.onWaveform(0.5, 48_000_000)
        old.listener.onFailure("stale failure")
        assertEquals(1, old.closed)
        assertEquals(0L, h.probe.snapshot.waveformCallbacks)
        h.probe.start(5)
        old.listener.onFft(70.0, 48_000_000)
        assertEquals(0L, h.probe.snapshot.fftCallbacks)
        h.last.listener.onFft(1.0, 48_000_000)
        assertEquals(1L, h.probe.snapshot.fftCallbacks)
        assertEquals(5, h.last.rate)
    }

    @Test fun partialInitializationFailureClosesAndDoesNotRetry() {
        val h = Harness()
        h.configure = { it.startFailure = AudioCaptureException("unsupported effect") }
        h.probe.updateEnvironment(active)
        h.probe.start()
        assertEquals(1, h.last.closed)
        assertEquals(AudioProbeStatus.ERROR, h.probe.snapshot.status)
        assertFalse(h.probe.requested)
        h.probe.updateEnvironment(active)
        assertEquals(1, h.sessions.size)
        assertEquals(AudioProbeStatus.ERROR, h.probe.snapshot.status)
    }

    @Test fun nativePermissionFailureReleasesPartialSession() {
        val h = Harness()
        h.configure = { it.startFailure = SecurityException() }
        h.probe.updateEnvironment(active)
        h.probe.start()
        assertEquals(1, h.last.closed)
        assertEquals(AudioProbeStatus.PERMISSION_REQUIRED, h.probe.snapshot.status)
    }

    @Test fun factoryFailureIsVisibleWithoutCreatingAResource() {
        val probe = AudioCaptureProbe({ throw UnsupportedOperationException() }, {})
        probe.updateEnvironment(active)
        probe.start()
        assertEquals(AudioProbeStatus.ERROR, probe.snapshot.status)
        assertFalse(probe.requested)
    }

    @Test fun invalidCallbackAndNativeFailureReleaseCapture() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        h.probe.start()
        h.last.listener.onWaveform(Double.NaN, 48_000_000)
        assertEquals(1, h.last.closed)
        assertEquals(AudioProbeStatus.ERROR, h.probe.snapshot.status)
        h.probe.start()
        h.last.listener.onFft(1.0, 0)
        assertEquals(1, h.last.closed)
        h.probe.start()
        h.last.listener.onFailure("callback stall")
        assertEquals(AudioProbeStatus.ERROR, h.probe.snapshot.status)
        assertEquals(1, h.last.closed)
    }

    @Test fun cleanupFailureIsReportedAndDoesNotRestoreCapture() {
        val h = Harness()
        h.configure = { it.closeFailure = true }
        h.probe.updateEnvironment(active)
        h.probe.start()
        h.probe.stop()
        assertEquals(AudioProbeStatus.ERROR, h.probe.snapshot.status)
        assertTrue(h.probe.snapshot.message.contains("cleanup failed"))
        h.probe.updateEnvironment(active)
        assertEquals(1, h.sessions.size)
    }

    @Test fun closeIsFinalAndLateEventsAreIgnored() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        h.probe.start()
        val old = h.last
        h.probe.close()
        h.probe.close()
        h.probe.start()
        h.probe.updateEnvironment(active)
        old.listener.onFailure("late")
        assertEquals(1, h.sessions.size)
        assertEquals(1, old.closed)
        assertEquals(AudioProbeStatus.CLOSED, h.probe.snapshot.status)
    }

    @Test fun borrowedBuffersFeedAnalysisAndStopResetsProcessedState() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        h.probe.start()
        val waveform = ByteArray(512) { 160.toByte() }
        val fft = ByteArray(512).apply { this[4] = 32 }
        h.last.listener.onWaveformSamples(waveform, 48_000_000)
        h.last.listener.onFftSamples(fft, 48_000_000)
        val frame = h.probe.snapshot.analysis
        assertTrue(frame.validInput)
        assertEquals(0.25, frame.rmsAmplitude, 0.0)
        assertTrue(frame.bassEnergy > 0)
        waveform.fill(128.toByte()); fft.fill(0)
        assertTrue(frame.bassEnergy > 0) // Captured buffers are not retained by analysis.
        h.probe.stop()
        assertFalse(h.probe.snapshot.analysis.validInput)
        assertEquals(0.0, h.probe.snapshot.analysis.smoothedIntensity, 0.0)
    }

    @Test fun oldSessionCannotFeedRawDataIntoNewAnalysis() {
        val h = Harness()
        h.probe.updateEnvironment(active)
        h.probe.start()
        val old = h.last.listener
        h.probe.stop()
        h.probe.start()
        old.onWaveformSamples(ByteArray(512), 48_000_000)
        old.onFftSamples(ByteArray(512) { 100 }, 48_000_000)
        assertEquals(0L, h.probe.snapshot.fftCallbacks)
        assertFalse(h.probe.snapshot.analysis.validInput)
    }
}
