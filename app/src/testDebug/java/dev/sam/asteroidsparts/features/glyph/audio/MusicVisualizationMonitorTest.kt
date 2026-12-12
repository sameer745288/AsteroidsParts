package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFixtures
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import org.junit.Assert.*
import org.junit.Test

class MusicVisualizationMonitorTest {
    private class Session : AudioCaptureSession {
        lateinit var listener: AudioCaptureListener
        var closed = 0
        var rate = 0
        var fail = false
        override fun start(rateHz: Int, listener: AudioCaptureListener): AudioCaptureFormat {
            this.listener = listener; rate = rateHz
            if (fail) throw AudioCaptureException("initialization")
            return AudioCaptureFormat(512, rateHz * 1000, 48000000)
        }
        override fun close() { closed++ }
        fun audio(amplitude: Double = 0.5, bin: Int = 2) {
            listener.onWaveformSamples(AudioAnalysisFixtures.waveform(amplitude = amplitude, bin = bin), 48000000)
            listener.onFftSamples(AudioAnalysisFixtures.fft(amplitude = amplitude, bin = bin), 48000000)
        }
    }
    private class Harness {
        var now = 0L
        var environment = MusicMonitorEnvironment(true, true, true, true, true)
        var mode = MusicVisualizationMode.BAND_INTENSITY
        var style = MusicAnimationStyle.BRIGHTNESS_PULSE
        var failStart = false
        val sessions = mutableListOf<Session>()
        val output = mutableListOf<GlyphFrame?>()
        val live = mutableListOf<MusicLiveSnapshot>()
        val monitor = MusicVisualizationMonitor(
            { Session().also { it.fail = failStart; sessions += it } }, { output += it }, { now },
            onLiveState = { live += it })
        val last get() = sessions.last()
        fun update() = monitor.update(environment, mode, style)
        fun start() { update(); monitor.start() }
        fun signal(time: Long, amplitude: Double = 0.5) { now = time; last.audio(amplitude) }
        fun render(time: Long) { now = time; monitor.tick() }
        fun isOff() = output.lastOrNull()?.copyChannels()?.all { it == 0 } ?: true
        fun illuminate() { signal(now + 50); signal(now + 50); render(now + 60); assertFalse(isOff()) }
    }

    @Test fun explicitStartAndEveryEligibilityGateAreRequired() {
        for (gate in 0..4) {
            val h = Harness()
            h.environment = when (gate) {
                0 -> h.environment.copy(enabled = false)
                1 -> h.environment.copy(policyAllowed = false)
                2 -> h.environment.copy(permissionGranted = false)
                3 -> h.environment.copy(musicActive = false)
                else -> h.environment.copy(presentationAvailable = false)
            }
            h.update()
            assertTrue(h.sessions.isEmpty())
            h.monitor.start()
            assertTrue(h.sessions.isEmpty())
            assertTrue(h.isOff())
            h.monitor.close()
        }
    }

    @Test fun startUsesTwentyHzAndStopSynchronouslyReleasesCaptureAndOutput() {
        val h = Harness(); h.start(); h.monitor.start()
        assertEquals(1, h.sessions.size)
        assertEquals(20, h.last.rate)
        h.illuminate()
        h.monitor.stop()
        assertEquals(1, h.last.closed)
        assertFalse(h.monitor.running)
        assertNull(h.output.last())
        assertNull(h.monitor.nextTickDelayMs())
    }

    @Test fun allModesUseTheExistingAnalysisAndProduceBoundedFrames() {
        for (mode in MusicVisualizationMode.entries) for (style in MusicAnimationStyle.entries) {
            val h = Harness(); h.mode = mode; h.style = style; h.start()
            h.signal(0, 0.0); h.signal(100); h.render(160)
            assertFalse(h.isOff())
            assertEquals(36, h.output.last()!!.copyChannels().size)
            assertSame(h.output.last(), h.live.last().frame)
            assertSame(h.monitor.snapshot.analysis, h.live.last().analysis)
            assertEquals(style, h.live.last().style)
            assertTrue(h.output.last()!!.copyChannels().all { it in 0..4095 })
            h.monitor.close()
        }
    }

    @Test fun pauseReleasesAndResumeRequiresFreshInput() {
        val h = Harness(); h.start(); h.illuminate()
        val old = h.last
        h.environment = h.environment.copy(musicActive = false); h.update()
        assertTrue(h.isOff()); assertEquals(1, old.closed)
        h.environment = h.environment.copy(musicActive = true); h.update()
        assertEquals(2, h.sessions.size)
        h.render(h.now + 34); assertTrue(h.isOff())
        val callbacks = h.monitor.snapshot.fftCallbacks
        old.audio()
        assertEquals(callbacks, h.monitor.snapshot.fftCallbacks)
        h.illuminate()
    }

    @Test fun preemptionReleasesResetsAndNeverReplaysOldBeatCounters() {
        val h = Harness(); h.mode = MusicVisualizationMode.BEAT_TRIGGER; h.start()
        h.signal(0, 0.0); h.signal(100); h.render(130); assertFalse(h.isOff())
        val old = h.last
        h.environment = h.environment.copy(presentationAvailable = false); h.update()
        h.now = 600; old.audio(); h.monitor.tick()
        assertTrue(h.isOff())
        assertEquals(1, old.closed)
        h.environment = h.environment.copy(presentationAvailable = true); h.update()
        h.render(634); assertTrue(h.isOff())
        h.signal(650, 0.0); h.render(684); assertTrue(h.isOff())
        h.signal(750); h.render(780); assertFalse(h.isOff())
    }

    @Test fun masterOrBatteryPolicyBlocksImmediatelyAndCanResumeFresh() {
        val h = Harness(); h.start(); h.illuminate()
        h.environment = h.environment.copy(policyAllowed = false); h.update()
        assertTrue(h.isOff()); assertEquals(1, h.last.closed)
        h.environment = h.environment.copy(policyAllowed = true); h.update()
        assertEquals(2, h.sessions.size)
        assertTrue(h.isOff())
        h.illuminate()
    }

    @Test fun conflatedBriefPreemptionStillResetsThePulseAndCaptureGeneration() {
        val h = Harness(); h.mode = MusicVisualizationMode.BEAT_TRIGGER; h.start()
        h.signal(0, 0.0); h.signal(100); h.render(130); assertFalse(h.isOff())
        val old = h.last
        // A fast animation started/ended before the host observed its availability flow.
        h.environment = h.environment.copy(presentationAvailable = true, presentationEpoch = 1)
        h.update()
        assertEquals(1, old.closed)
        assertEquals(2, h.sessions.size)
        h.render(164); assertTrue(h.isOff())
        old.audio(); h.render(198); assertTrue(h.isOff())
    }

    @Test fun disablingFeatureReleasesWithoutChangingSavedMode() {
        val h = Harness(); h.mode = MusicVisualizationMode.INVERTED_BAND_INTENSITY; h.start(); h.illuminate()
        h.environment = h.environment.copy(enabled = false); h.update()
        assertTrue(h.isOff()); assertEquals(1, h.last.closed)
        h.environment = h.environment.copy(enabled = true); h.update()
        assertEquals(2, h.sessions.size)
        h.illuminate()
    }

    @Test fun permissionRevocationStopsAndDoesNotAutomaticallyReopenOnGrant() {
        val h = Harness(); h.start(); h.illuminate()
        h.environment = h.environment.copy(permissionGranted = false); h.update()
        assertEquals(AudioProbeStatus.PERMISSION_REQUIRED, h.monitor.snapshot.status)
        assertTrue(h.isOff()); assertEquals(1, h.last.closed)
        h.environment = h.environment.copy(permissionGranted = true); h.update()
        assertEquals(1, h.sessions.size)
        h.monitor.stop(); h.monitor.start()
        assertEquals(2, h.sessions.size)
    }

    @Test fun modeSwitchClearsOldEnvelopesAndNeedsNewFft() {
        val h = Harness(); h.start(); h.illuminate()
        h.mode = MusicVisualizationMode.BEAT_TRIGGER; h.update()
        assertTrue(h.isOff())
        assertNotNull(h.output.last()) // Mode reset blanks the retained stream, rather than releasing it.
        h.render(h.now + 34); assertTrue(h.isOff())
        assertEquals(1, h.sessions.size)
        h.last.listener.onWaveform(0.5, 48000000)
        h.render(h.now + 34); assertTrue(h.isOff())
    }

    @Test fun styleSwitchBlanksTheRetainedRequestWithoutCaptureRestartOrAnalysisReset() {
        val h = Harness(); h.start(); h.illuminate()
        val analysis = h.monitor.snapshot.analysis
        h.style = MusicAnimationStyle.PROGRESS_FILL
        h.update()
        assertSame(analysis, h.monitor.snapshot.analysis)
        assertTrue(h.output.last()!!.isOff())
        assertEquals(1, h.sessions.size)
        assertEquals(1L, h.monitor.captureStarts)
        assertEquals(0, h.last.closed)
        assertEquals(MusicAnimationStyle.PROGRESS_FILL, h.live.last().style)
        h.illuminate()
        val values = h.output.last()!!.copyChannels()
        assertTrue((0..19).any { values[it] == 0 })
        assertTrue((0..19).any { values[it] == 4095 })
    }

    @Test fun staleInputAndSilenceDecayOffWithoutKeepingAnimationTimerAlive() {
        val h = Harness(); h.start(); h.illuminate()
        h.render(1000)
        assertTrue(h.isOff())
        assertNull(h.monitor.nextTickDelayMs())
        h.signal(1100); h.signal(1150); h.render(1210); assertFalse(h.isOff())
        h.signal(1250, 0.0); h.render(1500)
        assertTrue(h.isOff())
    }

    @Test fun duplicateFramesAreSuppressedBeforeTheController() {
        val h = Harness(); h.start(); h.illuminate()
        h.render(200)
        val count = h.output.size
        h.render(200); h.render(200)
        assertEquals(count, h.output.size)
        assertTrue(h.monitor.duplicateFrames >= 2)
        // The absolute next slot stays at 227 ms despite repeated attempts at 200 ms.
        assertEquals(27L, h.monitor.nextTickDelayMs())
    }

    @Test fun pulseDecayDeliversOffWithoutReleasingDuringMeaningfulHeldAudio() {
        val h = Harness(); h.mode = MusicVisualizationMode.BEAT_TRIGGER; h.start()
        h.signal(0, 0.0); h.signal(100); h.render(130)
        assertFalse(h.isOff())
        for (time in 150L..1000L step 50) { h.signal(time); h.render(time + 1) }
        assertNotNull(h.output.last())
        assertTrue(h.output.last()!!.isOff())
        assertFalse(h.output.contains(null))
        assertEquals(1, h.sessions.size)
        assertTrue(h.live.last().capturing)
    }

    @Test fun shortSilentGapRetainsOffFrameAndSustainedSilenceReleasesOnlyHardwareRequest() {
        val h = Harness(); h.start(); h.illuminate()
        h.signal(200, 0.0); h.render(500)
        assertTrue(h.isOff())
        assertNotNull(h.output.last()) // Off data, still an owned request.
        assertNull(h.monitor.nextTickDelayMs()) // No animation polling.
        assertNotNull(h.monitor.nextWakeDelayMs()) // One ownership expiry deadline.
        h.render(2100)
        assertNull(h.output.last())
        assertEquals("sustained_inactivity", h.monitor.releaseReason)
        assertEquals(0, h.last.closed) // Capture still detects a genuine future onset.
        assertNull(h.monitor.nextWakeDelayMs())
        h.signal(2200); h.signal(2250); h.render(2310)
        assertFalse(h.isOff())
        assertEquals(1, h.sessions.size)
    }

    @Test fun callbackExpiryCannotCancelTheFinalOffFrame() {
        val h = Harness(); h.mode = MusicVisualizationMode.BEAT_TRIGGER; h.start()
        h.signal(0, 0.0); h.signal(100); h.render(130); assertFalse(h.isOff())
        h.signal(500) // Pulse expired before next scheduler query, but the last output is lit.
        assertNotNull(h.monitor.nextTickDelayMs())
        h.render(534)
        assertTrue(h.output.last()!!.isOff())
        assertNull(h.monitor.nextTickDelayMs())
    }

    @Test fun sharedSnapshotsCarryTheSameFrameAndAnalysisWithoutASecondEngineOrCapture() {
        val h = Harness(); h.start(); h.illuminate()
        val live = h.live.last()
        assertSame(h.output.last(), live.frame)
        assertSame(h.monitor.snapshot.analysis, live.analysis)
        assertTrue(live.available(h.now))
        val starts = h.sessions.size
        repeat(100) { live.available(h.now); live.frame.copyChannels() } // Read-only UI observation.
        assertEquals(starts, h.sessions.size)
        val old = h.last
        h.monitor.stop()
        assertFalse(h.live.last().capturing)
        assertFalse(h.live.last().monitorRunning)
        assertTrue(h.live.last().frame.isOff())
        val publicationCount = h.live.size
        old.audio()
        assertEquals(publicationCount, h.live.size)
    }

    @Test fun twentyHzAnalysisAndThirtyHzRenderingRemainIndependentOverOneMinute() {
        val h = Harness(); h.start()
        var scheduledAt: Long? = null
        // Model the host's absolute deadline admission, not a real-time sleep or fake beat clock.
        for (time in 0L..60000L) {
            h.now = time
            if (time % 50 == 0L) h.last.audio(0.35 + 0.15 * kotlin.math.sin(time / 500.0))
            if (scheduledAt?.let { time >= it } == true) {
                scheduledAt = null
                h.monitor.tick()
            }
            val due = h.monitor.nextWakeDelayMs()?.let { time + it }
            if (due != null && (scheduledAt == null || due < scheduledAt)) scheduledAt = due
            if (due == null) scheduledAt = null
        }
        assertEquals(1201L, h.monitor.validAnalysisUpdates)
        assertTrue("render attempts=${h.monitor.renderedFrames}", h.monitor.renderedFrames in 1798L..1800L)
        assertEquals(0L, h.monitor.renderClock.missedDeadlines)
        assertEquals(1L, h.monitor.captureStarts)
        assertFalse(h.output.contains(null))
        assertEquals(1, h.sessions.size)
    }

    @Test fun routeChangeReleasesBeforeNewCaptureAndRejectsOldCallbacks() {
        val h = Harness(); h.start(); h.illuminate()
        val old = h.last
        h.monitor.routeChanged()
        assertEquals(1, old.closed); assertEquals(2, h.sessions.size)
        assertTrue(h.isOff())
        old.audio()
        assertEquals(0, h.monitor.snapshot.fftCallbacks)
        h.illuminate()
    }

    @Test fun captureInitializationRecoveryIsBoundedAndRestartable() {
        val h = Harness(); h.failStart = true; h.start()
        for (deadline in listOf(250L, 1250L, 4250L)) h.render(deadline)
        assertEquals(4, h.sessions.size)
        assertTrue(h.sessions.all { it.closed == 1 })
        assertNull(h.monitor.nextTickDelayMs())
        h.render(10000); assertEquals(4, h.sessions.size)
        h.monitor.stop(); h.failStart = false; h.monitor.start()
        assertEquals(AudioProbeStatus.CAPTURING, h.monitor.snapshot.status)
    }

    @Test fun stalledCallbacksReleaseAndRecoverWithFreshSession() {
        val h = Harness(); h.start(); h.illuminate()
        val old = h.last
        h.now = 5200; h.monitor.checkHealth()
        assertEquals(AudioProbeStatus.ERROR, h.monitor.snapshot.status)
        assertEquals(1, old.closed); assertTrue(h.isOff())
        h.render(5450)
        assertEquals(2, h.sessions.size)
        assertTrue(h.isOff())
    }

    @Test fun closeRejectsLateCallbacksAndAllFutureWork() {
        val h = Harness(); h.start(); h.illuminate()
        val old = h.last
        h.monitor.close(); h.monitor.close()
        val count = h.output.size
        old.audio(); h.monitor.start(); h.monitor.tick(); h.monitor.routeChanged()
        h.update()
        assertEquals(1, old.closed)
        assertEquals(count, h.output.size)
        assertEquals(1, h.sessions.size)
    }
}
