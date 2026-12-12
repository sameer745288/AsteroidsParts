package dev.sam.asteroidsparts.debug

import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class GlyphSteppedFillDiagnosticTest {
    @Test fun allFifteenStepsHaveExactPrefixCoverageAndZeroOutsideTheSelectedStrip() {
        val steps = GlyphSteppedFillDiagnostic.steps()
        assertEquals(15, steps.size)
        for (strip in GlyphStrip.entries) {
            val group = steps.filter { it.strip == strip }
            assertEquals(listOf(0, 25, 50, 75, 100), group.map { it.percent })
            for (step in group) {
                val raw = step.frame.copyChannels()
                assertTrue(raw.indices.filter { it !in strip.channels }.all { raw[it] == 0 })
                val amount = strip.channels.count() * step.percent / 100.0
                val full = amount.toInt()
                val boundary = amount - full
                for ((index, channel) in strip.channels.withIndex()) {
                    if (index < full) assertEquals(4095, raw[channel])
                    else if (index == full && boundary > 0) assertEquals(boundary * 4095, raw[channel].toDouble(), 0.5)
                    else assertEquals(0, raw[channel])
                }
            }
        }
    }

    @Test fun runnerWritesOnlyFifteenFramesAndClearsOnceUsingTheSuppliedBrightness() = runBlocking {
        val frames = mutableListOf<GlyphFrame>()
        var clears = 0
        val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) { assertEquals(3, brightnessLevel); frames += frame }
            override fun clear() { clears++ }
        }
        GlyphSteppedFillDiagnostic.play(hardware, 3, stepMs = 0)
        assertEquals(15, frames.size)
        assertEquals(1, clears)
    }

    @Test fun cancellationClearsBeforeReturningWithoutSendingQueuedSteps() = runBlocking {
        withTimeout(3000) {
            val first = CompletableDeferred<Unit>()
            var writes = 0
            var clears = 0
            val hardware = object : GlyphHardware {
                override fun render(frame: GlyphFrame, brightnessLevel: Int) { writes++; first.complete(Unit) }
                override fun clear() { clears++ }
            }
            val job = launch { GlyphSteppedFillDiagnostic.play(hardware, 3) }
            first.await()
            job.cancelAndJoin()
            assertEquals(1, writes)
            assertEquals(1, clears)
        }
    }

    @Test fun writeFailureStillClearsTheOwnedSession() = runBlocking {
        var clears = 0
        val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) { throw IllegalStateException("binder failure") }
            override fun clear() { clears++ }
        }
        try { GlyphSteppedFillDiagnostic.play(hardware, 3, stepMs = 0); fail("Expected failure") }
        catch (_: IllegalStateException) { assertEquals(1, clears) }
    }
}
