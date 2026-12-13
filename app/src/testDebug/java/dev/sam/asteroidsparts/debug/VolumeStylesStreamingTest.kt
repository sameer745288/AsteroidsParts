package dev.sam.asteroidsparts.debug

import android.os.IBinder
import com.nothing.thirdparty.IGlyphService
import dev.sam.asteroidsparts.features.glyph.controller.*
import dev.sam.asteroidsparts.features.glyph.engine.*
import dev.sam.asteroidsparts.features.glyph.hardware.*
import dev.sam.asteroidsparts.features.glyph.volume.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class VolumeStylesStreamingTest {
    private class Bridge : IGlyphService {
        val opens = AtomicInteger(); val closes = AtomicInteger()
        val sent = Channel<IntArray>(Channel.UNLIMITED)
        override fun asBinder(): IBinder? = null
        override fun register(value: String) = true
        override fun registerSDK(a: String, b: String) = true
        override fun openSession() { opens.incrementAndGet() }
        override fun closeSession() { closes.incrementAndGet() }
        override fun setFrameColors(values: IntArray) { sent.trySend(values.copyOf()) }
    }

    @Test fun allNativeStepsInBothStylesUseSingleScalingAtEveryBrightness() = runBlocking {
        for (style in VolumeIndicatorStyle.entries) for (brightness in 1..8) {
            val bridge = Bridge()
            val adapter = GlyphAdapterHardware(bridge, "test")
            val steps = GlyphSteppedVolumeDiagnostic.steps(0, 15, style = style)
            GlyphSteppedVolumeDiagnostic.play(adapter, brightness, steps, stepMs = 0)
            for (step in steps) {
                val actual = bridge.sent.receive()
                val raw = step.frame.copyChannels()
                for (channel in 0..35) assertEquals(raw[channel] * Phone3aGlyphProfile.driverBrightness(brightness) / 255, actual[channel])
                if (style == VolumeIndicatorStyle.ROUNDED_FILL)
                    assertTrue(actual.all { it == 0 || it == 4095 * Phone3aGlyphProfile.driverBrightness(brightness) / 255 })
                assertTrue(actual.indices.filter { it !in 20..30 }.all { actual[it] == 0 })
            }
            assertTrue(bridge.sent.receive().all { it == 0 })
            assertEquals(1, bridge.opens.get()); assertEquals(1, bridge.closes.get())
        }
    }

    @Test fun diagnosticLiveAndPreviewShareBothStyleProjectionsAndLogsIdentifyTheStyle() {
        for (style in VolumeIndicatorStyle.entries) {
            val preview = GlyphGeneratedPatterns.volume(GlyphStrip.RIGHT, style)
            val steps = GlyphSteppedVolumeDiagnostic.steps(0, 15, style = style)
            for (step in steps) {
                assertEquals(style, step.style)
                assertTrue(step.frame.sameChannels(step.reading.frame(style)))
                assertTrue(step.report(step.frame, IntArray(36)).contains("style=${style.name}"))
            }
            // Same rational fraction is also present in the simulated preview's rising section.
            for (index in 0..59) assertTrue(preview[index].sameChannels(MediaVolumeReading(index, 0, 59).frame(style)))
        }
    }

    @Test fun activeStyleSwitchAndIdenticalRoundedEventsKeepOneObserverAndOneBinderSession() = runBlocking {
        withTimeout(5000) {
            val now = AtomicLong(1000)
            val coordinator = GlyphPlaybackCoordinator(MutableStateFlow(GlyphRuntimePolicy.Allowed(8)), nowMillis = now::get)
            val bridge = Bridge(); val metrics = GlyphStreamMetrics()
            var reading = MediaVolumeReading(4, 0, 15)
            var callback: ((MediaVolumeEvent) -> Unit)? = null
            var registrations = 0; var cleanups = 0
            val source = object : MediaVolumeEventSource {
                override fun read() = reading
                override fun observe(onEvent: (MediaVolumeEvent) -> Unit): AutoCloseable {
                    registrations++; callback = onEvent
                    return AutoCloseable { cleanups++; callback = null }
                }
            }
            val monitor = VolumeIndicatorMonitor(source, now::get, { frame, expiry ->
                coordinator.setPersistentFrame(GlyphPersistentSource.VOLUME_INDICATOR, frame, expiresAtMs = expiry)
            })
            val output = launch {
                coordinator.maintainPersistentOutput({ throw it }) {
                    holdGlyphFrames(GlyphAdapterHardware(bridge, "test"), it, metrics,
                        trackedSource = GlyphPersistentSource.VOLUME_INDICATOR, nowMillis = now::get)
                }
            }
            try {
                monitor.update(true, true); monitor.start()
                reading = reading.copy(current = 5); callback!!(MediaVolumeEvent.ADJUSTMENT)
                assertArrayEquals(reading.frame().copyChannels(), bridge.sent.receive())
                val originalDeadline = monitor.deadlineMs
                now.set(1100); monitor.update(true, true, VolumeIndicatorStyle.ROUNDED_FILL)
                assertArrayEquals(reading.frame(VolumeIndicatorStyle.ROUNDED_FILL).copyChannels(), bridge.sent.receive())
                assertEquals(originalDeadline, monitor.deadlineMs)
                now.set(1200); reading = reading.copy(current = 6); callback!!(MediaVolumeEvent.ADJUSTMENT)
                while (metrics.duplicateWrites.get() == 0L) yield()
                assertEquals(2700L, monitor.deadlineMs)
                assertTrue(bridge.sent.tryReceive().isFailure)
                assertEquals(2L, metrics.writes.get())
                now.set(1400); callback!!(MediaVolumeEvent.ADJUSTMENT)
                assertEquals(2700L, monitor.deadlineMs)
                now.set(1500); monitor.update(true, true, VolumeIndicatorStyle.FRACTIONAL_FILL)
                assertArrayEquals(reading.frame().copyChannels(), bridge.sent.receive())
                assertEquals(2700L, monitor.deadlineMs)
                assertEquals(1, registrations); assertEquals(0, cleanups)
                assertEquals(1, bridge.opens.get()); assertEquals(0, bridge.closes.get())
                now.set(2700); monitor.tick()
                assertTrue(bridge.sent.receive().all { it == 0 })
            } finally { monitor.close(); output.cancelAndJoin() }
            assertEquals(1, bridge.closes.get()); assertEquals(1, cleanups)
        }
    }
}
