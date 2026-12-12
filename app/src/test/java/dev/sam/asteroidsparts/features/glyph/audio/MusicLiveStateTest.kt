package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisEngine
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFixtures
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import org.junit.Assert.*
import org.junit.Test

class MusicLiveStateTest {
    private fun live(time: Long, silent: Boolean = false, frame: GlyphFrame = GlyphFrame.uniform(1000)) =
        MusicLiveSnapshot(capturing = true, monitorRunning = true, frame = frame,
            analysis = AudioAnalysisFrame(DoubleArray(15) { if (silent) 0.0 else it / 15.0 },
                0.2, if (silent) 0.0 else 0.7, if (silent) 0.0 else 0.7, 0.1, 0.1, 0.1,
                1.0, silent, false, true, false, 0, null, waveformTimestampMs = time, fftTimestampMs = time))

    @Test fun liveSelectionDoesNotDependOnAnySyntheticPlayback() {
        val value = live(100)
        assertTrue(value.available(150))
        for (band in 0..14) assertEquals(band / 15.0, value.analysis.bandLevel(band), 0.0)
    }

    @Test fun capturedSilenceStaysLiveWithoutSwitchingToDemo() {
        val selection = MusicPreviewSelection()
        for (time in 0L..5000L step 50)
            assertEquals(MusicPreviewSelection.Kind.LIVE, selection.select(true, true, live(time, true), time))
    }

    @Test fun stopOnlyStopsTheDeviceSelectionAndDoesNotAlterLiveWaveformOrMonitor() {
        val selection = MusicPreviewSelection()
        val value = live(100)
        selection.select(true, true, value, 100)
        assertEquals(MusicPreviewSelection.Kind.STOPPED, selection.select(false, true, value, 150))
        assertTrue(value.monitorRunning)
        assertTrue(value.available(150))
        assertTrue(value.analysis.bandLevel(12) > 0)
    }

    @Test fun noLiveAudioSelectsExplicitDemoImmediately() {
        assertEquals(MusicPreviewSelection.Kind.DEMO,
            MusicPreviewSelection().select(true, true, MusicLiveSnapshot(), 0))
    }

    @Test fun demoTransitionsImmediatelyToLiveAndDoesNotRetainItsFrame() {
        val selection = MusicPreviewSelection()
        selection.select(true, true, MusicLiveSnapshot(), 0)
        assertEquals(MusicPreviewSelection.Kind.LIVE, selection.select(true, true, live(100), 100))
        assertEquals(1000, live(100).frame.copyChannels()[0])
    }

    @Test fun unavailableInputClearsOldFramesAndDelaysDemoAdmission() {
        val selection = MusicPreviewSelection()
        selection.select(true, true, live(0), 0)
        assertEquals(MusicPreviewSelection.Kind.WAITING, selection.select(true, true, MusicLiveSnapshot(), 100))
        assertEquals(MusicPreviewSelection.Kind.WAITING, selection.select(true, true, MusicLiveSnapshot(), 849))
        assertEquals(MusicPreviewSelection.Kind.DEMO, selection.select(true, true, MusicLiveSnapshot(), 850))
    }

    @Test fun briefLossAndResumeNeverStartsDemoAndResetsFallbackDeadline() {
        val selection = MusicPreviewSelection()
        selection.select(true, true, live(0), 0)
        selection.select(true, true, MusicLiveSnapshot(), 100)
        assertEquals(MusicPreviewSelection.Kind.LIVE, selection.select(true, true, live(700), 700))
        assertNull(selection.fallbackAt())
    }

    @Test fun stoppingTheMonitorCannotAutomaticallyStartPhysicalDemoPlayback() {
        val selection = MusicPreviewSelection()
        assertFalse(selection.visualOnlyDemo(false))
        assertTrue(selection.visualOnlyDemo(true))
        selection.select(true, true, live(0), 0)
        selection.select(true, true, MusicLiveSnapshot(), 100)
        assertEquals(MusicPreviewSelection.Kind.DEMO, selection.select(true, true, MusicLiveSnapshot(), 900))
        assertTrue(selection.visualOnlyDemo(false))
        selection.select(false, true, MusicLiveSnapshot(), 950)
        assertFalse(selection.visualOnlyDemo(false)) // A fresh explicit Play can use the original demo path.
    }

    @Test fun staleOrFutureFramesCannotAppearLiveAndClearPublishedDeviceProjection() {
        val stale = live(0)
        assertFalse(stale.available(651))
        assertFalse(stale.available(-1))
        val current = stale.current(651)
        assertFalse(current.capturing)
        assertTrue(current.frame.isOff())
        assertTrue(current.monitorRunning)
    }

    @Test fun invalidInputOrCaptureShutdownNeverQualifiesAsLive() {
        assertFalse(live(100).copy(capturing = false).available(100))
        assertFalse(live(100).copy(analysis = AudioAnalysisFrame.empty()).available(100))
    }

    @Test fun realAnalysisSilenceDecaysBandsAndShutdownReplacesTheSnapshot() {
        val engine = AudioAnalysisEngine()
        val tone = AudioAnalysisFixtures.process(engine, 0)
        var silent = tone
        for (time in 50L..2000L step 50) silent = AudioAnalysisFixtures.process(engine, time, amplitude = 0.0)
        assertTrue(silent.silent)
        for (band in 0..14) assertTrue(silent.bandLevel(band) < 0.01)
        val state = MusicLiveSnapshot(capturing = true, analysis = silent, frame = GlyphFrame.Off)
        assertTrue(state.available(2000))
        assertFalse(state.copy(capturing = false).available(2000))
    }

    @Test fun liveDeviceProjectionKeepsAllChannelsAndAppliesPreviewBrightnessOnce() {
        val frame = GlyphFrame.of(IntArray(36) { it * 100 })
        val channels = frame.toPreviewLevels(0.5f).channels
        assertNotNull(channels)
        for (channel in 0..35) assertEquals(channel * 100 / 4095f * (0.25f + 0.5f * 0.75f), channels!![channel], 0.0001f)
        assertEquals(3500, frame.copyChannels()[35])
    }

    @Test fun sourceSelectionUsesOnlyPlayingLocalSessionsAndDeduplicatesPackages() {
        val value = selectAudioSources(listOf(
            AudioSourceCandidate("a", "Player A", true, true),
            AudioSourceCandidate("a", "Duplicate", true, true),
            AudioSourceCandidate("b", "Player B", true, true),
            AudioSourceCandidate("c", "Paused", false, true),
            AudioSourceCandidate("d", "Remote cast", true, false)), true)
        assertEquals(listOf("Player A", "Player B"), value.apps.map { it.label })
        assertEquals("Detected active media apps · global audio mix", value.description)
    }

    @Test fun unknownAndStoppedSourcesHaveMeaningfulFallbacks() {
        assertEquals("System audio · source unavailable", selectAudioSources(emptyList(), true).description)
        assertEquals("No active audio source", selectAudioSources(emptyList(), false).description)
    }

    @Test fun activeIntervalsExcludePriorBlockedTimeAndRestartAfterCaptureResume() {
        val window = MusicRateWindow()
        assertNull(window.take(61900, longArrayOf(0, 0)))
        window.reset(61900, longArrayOf(0, 100))
        val sample = window.take(71900, longArrayOf(200, 400))!!
        assertEquals(20.0, sample.rate(0), 0.0)
        assertEquals(30.0, sample.rate(1), 0.0)
        window.clear()
        assertNull(window.take(120000, longArrayOf(200, 400)))
        window.reset(120000, longArrayOf(200, 400))
        assertEquals(20.0, window.take(130000, longArrayOf(400, 700))!!.rate(0), 0.0)
    }
}
