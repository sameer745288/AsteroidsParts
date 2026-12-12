package dev.sam.asteroidsparts.debug

import android.os.IBinder
import com.nothing.thirdparty.IGlyphService
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStreamMetrics
import org.junit.Assert.*
import org.junit.Test

class GlyphMusicAdapterTest {
    private class Bridge : IGlyphService {
        var opens = 0
        var closes = 0
        val writes = mutableListOf<IntArray>()
        override fun asBinder(): IBinder? = null
        override fun register(value: String): Boolean = true
        override fun registerSDK(a: String, b: String): Boolean = true
        override fun openSession() { opens++ }
        override fun closeSession() { closes++ }
        override fun setFrameColors(values: IntArray) { writes += values.copyOf() }
    }

    @Test fun rawTwelveBitMusicFramesReceiveGlobalBrightnessExactlyOnce() {
        for (level in 1..8) {
            val bridge = Bridge()
            val adapter = GlyphAdapterHardware(bridge, "test")
            val raw = GlyphFrame.of(IntArray(36) { if (it == 0) 4095 else 2048 })
            adapter.render(raw, level)
            adapter.render(raw, level)
            assertEquals(1, bridge.opens)
            assertEquals(4095 * Phone3aGlyphProfile.driverBrightness(level) / 255, bridge.writes[0][0])
            assertEquals(2048 * Phone3aGlyphProfile.driverBrightness(level) / 255, bridge.writes[0][1])
            assertEquals(4095, raw.copyChannels()[0])
            adapter.clear()
            assertTrue(bridge.writes.last().all { it == 0 })
            assertEquals(1, bridge.closes)
        }
    }

    @Test fun actualMusicBinderOpensAndClosesAreCountedIncludingReasonsAndBlankFrames() {
        val bridge = Bridge()
        val metrics = GlyphStreamMetrics()
        metrics.closeReason = { "sustained_inactivity" }
        val adapter = GlyphAdapterHardware(bridge, "test", metrics)
        adapter.render(GlyphFrame.uniform(2000), 3)
        repeat(20) { adapter.render(GlyphFrame.Off, 3) }
        adapter.render(GlyphFrame.uniform(3000), 3)
        assertEquals(1, bridge.opens)
        assertEquals(1L, metrics.openAttempts.get())
        assertEquals(1L, metrics.opened.get())
        assertEquals(0L, metrics.closed.get())
        adapter.clear()
        assertEquals(1, bridge.closes)
        assertEquals(1L, metrics.closeAttempts.get())
        assertEquals(1L, metrics.closed.get())
        assertTrue(metrics.reasons().contains("sustained_inactivity=1"))
        GlyphAdapterHardware(Bridge(), "unrelated feature").apply { render(GlyphFrame.Off, 3); clear() }
        assertEquals(1L, metrics.opened.get())
    }

    @Test fun allSteppedFramesReachBinderWithIndependentChannelsAndExactZeros() {
        for (brightness in 1..8) {
            val bridge = Bridge()
            var observed = 0
            val adapter = GlyphAdapterHardware(bridge, "test", onFrameSent = { raw, sent ->
                observed++
                assertArrayEquals(bridge.writes.last(), sent)
                val input = raw.copyChannels()
                for (channel in 0..35) {
                    assertEquals(input[channel] * Phone3aGlyphProfile.driverBrightness(brightness) / 255, sent[channel])
                    if (input[channel] == 0) assertEquals(0, sent[channel])
                }
            })
            val steps = GlyphSteppedFillDiagnostic.steps()
            for (step in steps) adapter.render(step.frame, brightness)
            assertEquals(15, observed)
            assertEquals(1, bridge.opens)
            assertEquals(15, bridge.writes.size)
            val half = bridge.writes[2] // Upper-left 50%: ten on, ten off; other strips off.
            assertTrue((0..9).all { half[it] > 0 })
            assertTrue((10..35).all { half[it] == 0 })
            adapter.clear()
            assertEquals(1, bridge.closes)
        }
    }
}
