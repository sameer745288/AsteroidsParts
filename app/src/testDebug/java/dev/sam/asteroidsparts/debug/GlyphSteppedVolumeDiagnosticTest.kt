package dev.sam.asteroidsparts.debug

import android.os.IBinder
import com.nothing.thirdparty.IGlyphService
import dev.sam.asteroidsparts.features.glyph.controller.*
import dev.sam.asteroidsparts.features.glyph.hardware.*
import dev.sam.asteroidsparts.features.glyph.volume.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class GlyphSteppedVolumeDiagnosticTest {
    private class Bridge : IGlyphService {
        var opens = 0
        var closes = 0
        val sent = mutableListOf<IntArray>()
        override fun asBinder(): IBinder? = null
        override fun register(value: String) = true
        override fun registerSDK(a: String, b: String) = true
        override fun openSession() { opens++ }
        override fun closeSession() { closes++ }
        override fun setFrameColors(values: IntArray) { sent += values.copyOf() }
    }

    @Test fun fixtureEnumeratesActualRangesInBothDirectionsWithoutAssumingFifteen() {
        for ((minimum, maximum) in listOf(0 to 15, 2 to 12, 5 to 20, 0 to 50)) {
            val up = GlyphSteppedVolumeDiagnostic.steps(minimum, maximum)
            val down = GlyphSteppedVolumeDiagnostic.steps(minimum, maximum, descending = true)
            assertEquals((minimum..maximum).toList(), up.map { it.reading.current })
            assertEquals(up.map { it.reading }.reversed(), down.map { it.reading })
            assertTrue(up.first().frame.isOff())
            assertEquals(List(11) { 4095 }, up.last().frame.copyChannels().slice(20..30))
        }
    }

    @Test fun unsupportedDiagnosticRangesAreRejectedBeforeAnyOutput() {
        for ((minimum, maximum) in listOf(-1 to 15, 3 to 3, 10 to 2, 0 to 128)) {
            try { GlyphSteppedVolumeDiagnostic.steps(minimum, maximum); fail("Expected unsupported range") }
            catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun realLiveMonitorPublishesTheSameFramesAsEveryDiagnosticStepIncludingZeroAndMute() {
        for ((minimum, maximum) in listOf(0 to 15, 2 to 12, 0 to 30)) {
            var reading = MediaVolumeReading(minimum, minimum, maximum)
            var callback: ((MediaVolumeEvent) -> Unit)? = null
            val output = mutableListOf<GlyphFrame?>()
            val source = object : MediaVolumeEventSource {
                override fun read() = reading
                override fun observe(onEvent: (MediaVolumeEvent) -> Unit): AutoCloseable {
                    callback = onEvent
                    return AutoCloseable { callback = null }
                }
            }
            val monitor = VolumeIndicatorMonitor(source, { 1000 }, { frame, _ -> output += frame })
            monitor.update(true, true); monitor.start()
            assertTrue(output.isEmpty())
            for (step in GlyphSteppedVolumeDiagnostic.steps(minimum, maximum).drop(1) +
                GlyphSteppedVolumeDiagnostic.steps(minimum, maximum, descending = true).drop(1)) {
                reading = step.reading
                callback!!(MediaVolumeEvent.ADJUSTMENT)
                if (step.frame.isOff()) { assertNull(output.last()); assertNull(monitor.deadlineMs) }
                else assertTrue(step.frame.sameChannels(checkNotNull(output.last())))
            }
            reading = MediaVolumeReading(maximum, minimum, maximum)
            callback!!(MediaVolumeEvent.ADJUSTMENT)
            reading = reading.copy(muted = true)
            callback!!(MediaVolumeEvent.ADJUSTMENT)
            assertNull(output.last()); assertNull(monitor.deadlineMs)
            assertTrue(output.none { it?.isOff() == true }) // Live zero removes ownership.
            monitor.close()
        }
    }

    @Test fun allSixteenStepsReachBinderExactlyAndRemainDistinctAtAllEightBrightnessLevels() = runBlocking {
        val steps = GlyphSteppedVolumeDiagnostic.steps(0, 15)
        for (brightness in 1..8) {
            val bridge = Bridge()
            var stage: GlyphVolumeStep? = null
            val reports = mutableListOf<String>()
            val adapter = GlyphAdapterHardware(bridge, "test", onFrameSent = { raw, scaled ->
                assertArrayEquals(bridge.sent.last(), scaled)
                assertTrue(checkNotNull(stage).frame.sameChannels(raw))
                reports += checkNotNull(stage).report(raw, scaled)
            })
            GlyphSteppedVolumeDiagnostic.play(adapter, brightness, steps, stepMs = 0, onStep = { stage = it })
            assertEquals(1, bridge.opens); assertEquals(1, bridge.closes)
            assertEquals(17, bridge.sent.size) // Sixteen deliberate data writes, then cleanup.
            assertEquals(16, bridge.sent.take(16).map { it.toList() }.toSet().size)
            val ceiling = Phone3aGlyphProfile.driverBrightness(brightness)
            for ((index, step) in steps.withIndex()) {
                val raw = step.frame.copyChannels()
                val sent = bridge.sent[index]
                for (channel in 0..35) assertEquals(raw[channel] * ceiling / 255, sent[channel])
                assertTrue(sent.indices.filter { it !in 20..30 }.all { sent[it] == 0 })
                assertTrue(reports[index].contains("index=$index min=0 max=15"))
                assertTrue(reports[index].contains("otherRawZero=true otherBinderZero=true"))
                if (brightness == 3) println("VolumeStepReference brightness=3 ${reports[index]}")
            }
            assertTrue(bridge.sent.first().all { it == 0 })
            assertTrue(bridge.sent.last().all { it == 0 })
        }
    }

    @Test fun diagnosticReportUsesActualSentArraysRatherThanRecomputingTransportValues() {
        val step = GlyphSteppedVolumeDiagnostic.steps(0, 15)[5]
        val supplied = IntArray(36) { if (it == 20) 123 else 0 }
        val report = step.report(step.frame, supplied)
        assertTrue(report.contains("full=3 boundaryRaw=2730"))
        assertTrue(report.contains("rawRight=[4095, 4095, 4095, 2730, 0, 0, 0, 0, 0, 0, 0]"))
        assertTrue(report.contains("binderRight=[123, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]"))
    }

    @Test fun cancellationStopsFurtherStepsAndClearsTheFiniteSession() = runBlocking {
        withTimeout(3000) {
            val first = CompletableDeferred<Unit>()
            var writes = 0; var clears = 0
            val hardware = object : GlyphHardware {
                override fun render(frame: GlyphFrame, brightnessLevel: Int) { writes++; first.complete(Unit) }
                override fun clear() { clears++ }
            }
            val job = launch { GlyphSteppedVolumeDiagnostic.play(hardware, 3, GlyphSteppedVolumeDiagnostic.steps(0, 15)) }
            first.await(); job.cancelAndJoin()
            assertEquals(1, writes); assertEquals(1, clears)
        }
    }

    @Test fun diagnosticFailureStillClearsBeforeReturning() = runBlocking {
        var clears = 0
        val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) { error("write failed") }
            override fun clear() { clears++ }
        }
        try {
            GlyphSteppedVolumeDiagnostic.play(hardware, 3, GlyphSteppedVolumeDiagnostic.steps(0, 15), stepMs = 0)
            fail("Expected failure")
        } catch (_: IllegalStateException) { assertEquals(1, clears) }
    }

    @Test fun sharedCallPriorityCancelsDiagnosticAndWaitsForClear() = runBlocking {
        withTimeout(3000) {
            val coordinator = GlyphPlaybackCoordinator(MutableStateFlow(GlyphRuntimePolicy.Allowed(3)))
            val first = CompletableDeferred<Unit>()
            var writes = 0; var clears = 0
            val hardware = object : GlyphHardware {
                override fun render(frame: GlyphFrame, brightnessLevel: Int) { writes++; first.complete(Unit) }
                override fun clear() { clears++ }
            }
            val playback = async {
                coordinator.play { brightness ->
                    GlyphSteppedVolumeDiagnostic.play(hardware, brightness, GlyphSteppedVolumeDiagnostic.steps(0, 15))
                }
            }
            first.await()
            coordinator.withCallPriority {
                coordinator.playCall { assertEquals(1, clears) }
            }
            assertEquals(GlyphPlaybackResult.Preempted, playback.await())
            assertEquals(1, writes); assertEquals(1, clears)
        }
    }

    @Test fun savedPolicyBlocksDiagnosticBeforeOpeningHardware() = runBlocking {
        val coordinator = GlyphPlaybackCoordinator(MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Blocked.MASTER_DISABLED))
        var invoked = false
        val result = coordinator.play { invoked = true }
        assertEquals(GlyphPlaybackResult.Blocked(GlyphRuntimePolicy.Blocked.MASTER_DISABLED), result)
        assertFalse(invoked)
    }
}
