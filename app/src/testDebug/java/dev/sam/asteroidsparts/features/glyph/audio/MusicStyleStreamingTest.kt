package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFixtures
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackCoordinator
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.engine.holdGlyphFrames
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class MusicStyleStreamingTest {
    @Test fun runtimeStyleSwitchUsesOneCaptureAndOneContinuousHardwareStream() = runBlocking {
        withTimeout(5000) {
            var now = 0L
            var captureStarts = 0
            var captureCloses = 0
            var streamOpens = 0
            lateinit var captureListener: AudioCaptureListener
            var live = MusicLiveSnapshot()
            val events = Channel<GlyphFrame?>(Channel.UNLIMITED)
            val coordinator = GlyphPlaybackCoordinator(MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3)))
            val hardware = object : GlyphHardware {
                override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                    assertEquals(3, brightnessLevel)
                    events.trySend(frame)
                }
                override fun clear() { events.trySend(null) }
            }
            val worker = launch {
                coordinator.maintainPersistentOutput({ throw it }) { frames ->
                    streamOpens++
                    holdGlyphFrames(hardware, frames)
                }
            }
            val monitor = MusicVisualizationMonitor(createSession = {
                object : AudioCaptureSession {
                    override fun start(rateHz: Int, listener: AudioCaptureListener): AudioCaptureFormat {
                        captureStarts++; captureListener = listener
                        return AudioCaptureFormat(512, rateHz * 1000, 48000000)
                    }
                    override fun close() { captureCloses++ }
                }
            }, publishFrame = {
                coordinator.setPersistentFrame(GlyphPersistentSource.MUSIC_VISUALIZATION, it, keepOff = it != null)
            }, nowMillis = { now }, onLiveState = { live = it })
            val environment = MusicMonitorEnvironment(true, true, true, true, true)
            fun sample(time: Long) {
                now = time
                captureListener.onWaveformSamples(AudioAnalysisFixtures.waveform(), 48000000)
                captureListener.onFftSamples(AudioAnalysisFixtures.fft(), 48000000)
            }
            try {
                monitor.update(environment, MusicVisualizationMode.BAND_INTENSITY, MusicAnimationStyle.BRIGHTNESS_PULSE)
                monitor.start()
                sample(50); sample(100); now = 160; monitor.tick()
                val bright = checkNotNull(events.receive())
                assertSame(live.frame, bright)
                assertEquals(1, bright.copyChannels().take(20).distinct().size)
                monitor.update(environment, MusicVisualizationMode.BAND_INTENSITY, MusicAnimationStyle.PROGRESS_FILL)
                assertTrue(checkNotNull(events.receive()).isOff()) // A frame write, not hardware.clear().
                sample(210); sample(260); now = 320; monitor.tick()
                val filled = checkNotNull(events.receive())
                assertSame(live.frame, filled)
                assertEquals(MusicAnimationStyle.PROGRESS_FILL, live.style)
                assertTrue(filled.copyChannels().take(20).any { it == 0 })
                assertTrue(filled.copyChannels().take(20).any { it == 4095 })
                assertEquals(1, streamOpens)
                assertEquals(1, captureStarts)
                assertEquals(0, captureCloses)
                monitor.stop()
                assertNull(events.receive())
                assertEquals(1, captureCloses)
            } finally { monitor.close(); worker.cancelAndJoin() }
        }
    }
}
