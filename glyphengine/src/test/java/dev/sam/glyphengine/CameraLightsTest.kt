package dev.sam.glyphengine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphSessionOwner
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CameraLightsTest {
    private var now = 1_000L
    private var due: Long? = null
    private var broken = false
    private var shown = IntArray(36)
    private var opens = 0

    private val driver = GlyphSessionOwner({ opens++; AutoCloseable { } }) {
        object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                if (broken) throw IOException()
                assertEquals(8, brightnessLevel)
                shown = frame.copyChannels()
            }
            override fun clear() {
                if (broken) throw IOException()
                shown = IntArray(36)
            }
        }
    }
    private val lights = CameraLights(driver, { now }) { due = now + it }
    private val full = IntArray(36) { 4095 }
    private val off = IntArray(36)

    /** Runs what is scheduled up to and including [time]. */
    private fun until(time: Long) {
        while (due?.let { it <= time } == true) {
            now = maxOf(now, checkNotNull(due))
            due = null
            lights.update()
        }
        now = time
    }

    @Test fun codesOfPhone3a() {
        assertEquals(CameraPattern.FILL, CameraPattern.of(106, 11))
        assertEquals(CameraPattern.COUNTDOWN_3S, CameraPattern.of(106, 15))
        assertEquals(CameraPattern.COUNTDOWN_10S, CameraPattern.of(106, 43))
        for (code in listOf(0, 3, 10, 14, 42, 47)) assertNull(CameraPattern.of(106, code))
        assertNull(CameraPattern.of(105, 11))
        assertNull(CameraPattern.of(120, 11))
    }

    @Test fun countdownRunsDownAndPulsesEverySecond() {
        val start = CameraPattern.COUNTDOWN_3S.channels(0)
        assertTrue((0..19).all { start[it] == 4095 } && (31..35).all { start[it] == 4095 })
        assertTrue((20..30).all { start[it] == 0 })
        val half = CameraPattern.COUNTDOWN_3S.channels(1_500)
        assertTrue((0..9).all { half[it] == 4095 } && (10..19).all { half[it] == 0 })
        assertEquals(2048, half[31])
        assertTrue(CameraPattern.COUNTDOWN_3S.channels(999)[31] < 10)
        assertEquals(4095, CameraPattern.COUNTDOWN_3S.channels(1_000)[31])
        for (pattern in listOf(CameraPattern.COUNTDOWN_3S, CameraPattern.COUNTDOWN_10S)) {
            assertArrayEquals(off, pattern.channels(pattern.durationMs))
            for (ms in 0..pattern.durationMs) GlyphFrame.of(pattern.channels(ms))
        }
    }

    @Test fun fillStaysOnUntilTurnedOff() {
        lights.request("a", CameraPattern.FILL)
        until(60_000)
        assertArrayEquals(full, shown)
        assertNull(due)
        lights.request("a", null)
        until(60_001)
        assertArrayEquals(off, shown)
        assertTrue(driver.acquire("other"))
    }

    @Test fun countdownEndsByItselfAndFreesTheLeds() {
        lights.request("a", CameraPattern.COUNTDOWN_3S)
        until(2_500)
        assertTrue(shown[0] == 4095 && shown[19] == 0)
        until(5_000)
        assertArrayEquals(off, shown)
        assertNull(due)
        assertTrue(driver.acquire("other"))
    }

    @Test fun newestSessionIsShownAndTheOlderOneReturns() {
        lights.request("fill", CameraPattern.FILL)
        lights.request("timer", CameraPattern.COUNTDOWN_3S)
        until(1_100)
        assertEquals(0, shown[25])
        until(4_100)
        assertArrayEquals(full, shown)
    }

    @Test fun repeatedRequestDoesNotRestartTheCountdown() {
        lights.request("a", CameraPattern.COUNTDOWN_3S)
        until(3_000)
        lights.request("a", CameraPattern.COUNTDOWN_3S)
        until(4_100)
        assertArrayEquals(off, shown)
    }

    @Test fun asteroidsPartsTakesTheLedsAndTheCameraReturnsAfterwards() {
        lights.request("a", CameraPattern.FILL)
        until(1_100)
        assertTrue(lights.withoutCamera { driver.acquire("glyph") })
        assertArrayEquals(off, shown)
        lights.request("b", CameraPattern.FILL)
        until(5_000)
        assertArrayEquals(off, shown)
        assertTrue(driver.render("glyph", IntArray(36) { 7 }, 8))
        assertTrue(driver.release("glyph"))
        lights.resume()
        until(5_001)
        assertArrayEquals(full, shown)
    }

    @Test fun countdownKeepsItsTimeWhilePaused() {
        lights.request("a", CameraPattern.COUNTDOWN_3S)
        until(1_100)
        assertTrue(lights.withoutCamera { driver.acquire("glyph") })
        until(6_000)
        driver.release("glyph")
        lights.resume()
        until(6_001)
        assertArrayEquals(off, shown)
        assertTrue(driver.acquire("other"))
    }

    @Test fun refusedGlyphLeaseGivesTheLedsBack() {
        lights.request("a", CameraPattern.FILL)
        until(1_100)
        assertFalse(lights.withoutCamera { false })
        until(1_101)
        assertArrayEquals(full, shown)
    }

    @Test fun clearTurnsEverySessionOff() {
        lights.request("a", CameraPattern.FILL)
        lights.request("b", CameraPattern.COUNTDOWN_10S)
        until(1_100)
        lights.clear()
        until(1_101)
        assertArrayEquals(off, shown)
        assertNull(due)
    }

    @Test fun hardwareErrorIsRetriedSlowly() {
        broken = true
        lights.request("a", CameraPattern.FILL)
        until(2_900)
        assertTrue(opens <= 10)
        broken = false
        until(3_500)
        assertArrayEquals(full, shown)
    }

    @Test fun idleCameraNeverTouchesTheHardware() {
        assertTrue(lights.withoutCamera { driver.acquire("glyph") })
        driver.release("glyph")
        lights.resume()
        assertNull(due)
        assertEquals(1, opens)
    }
}
