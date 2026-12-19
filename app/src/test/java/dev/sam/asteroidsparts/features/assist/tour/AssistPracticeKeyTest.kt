package dev.sam.asteroidsparts.features.assist.tour

import dev.sam.asteroidsparts.features.assist.AssistGesture
import org.junit.Assert.*
import org.junit.Test

class AssistPracticeKeyTest {
    private var now = 1_000L
    private val key = AssistPracticeKey { now }

    private fun press(hold: Long): AssistGesture? {
        assertNull(key.down())
        now += hold
        return key.up()
    }

    @Test fun oneTapIsASinglePressAfterTheDoublePressWindow() {
        assertNull(press(60))
        val token = key.deadline!!
        assertNull("too early", key.onDeadline(token))
        now = token.uptimeMillis
        assertEquals(AssistGesture.SINGLE, key.onDeadline(token))
        assertNull(key.onDeadline(token))
    }

    @Test fun twoTapsAreADoublePressWithNoSingleAfterwards() {
        assertNull(press(60))
        val first = key.deadline!!
        now += 100
        assertEquals(AssistGesture.DOUBLE, press(60))
        assertNull(key.deadline)
        now += 1_000
        assertNull(key.onDeadline(first))
    }

    @Test fun holdingIsALongPressWithNoSingleAfterwards() {
        assertEquals(AssistGesture.LONG, press(key.longPressMillis))
        assertNull(key.deadline)
        assertNull(key.up())
    }

    @Test fun aTapThenAHoldIsOnlyALongPress() {
        assertNull(press(60))
        now += 100
        assertEquals(AssistGesture.LONG, press(key.longPressMillis))
        assertNull(key.deadline)
    }

    @Test fun cancelDropsHeldAndWaitingPresses() {
        key.down(); now += 600; key.cancel()
        assertNull(key.up())
        now += 10
        press(60)
        val token = key.deadline!!
        key.cancel()
        now = token.uptimeMillis
        assertNull(key.onDeadline(token))
        assertNull(key.deadline)
    }
}
