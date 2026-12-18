package dev.sam.asteroidsparts.features.assist.runtime

import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyPress
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistKeyIngressTest {
    private var uid = 1000
    private val queue = ArrayDeque<Runnable>()
    private val received = mutableListOf<AssistKeyTransition>()
    private val ingress = AssistKeyIngress({ uid }, { queue += it }, { received += it })

    @Test fun reportsKeepTheirOrderIdentityAndTimesAcrossTheQueue() {
        ingress.onKey(4, down = true, downTime = 100, eventTime = 100, canceled = false)
        ingress.onKey(4, down = false, downTime = 100, eventTime = 180, canceled = false)
        ingress.onKey(4, down = true, downTime = 300, eventTime = 300, canceled = false)
        ingress.onKey(4, down = false, downTime = 300, eventTime = 350, canceled = true)
        assertTrue(received.isEmpty())
        drain()
        assertEquals(listOf(
            AssistKeyTransition.Down(AssistKeyPress(4, 100)),
            AssistKeyTransition.Up(AssistKeyPress(4, 100), 180),
            AssistKeyTransition.Down(AssistKeyPress(4, 300)),
            AssistKeyTransition.Up(AssistKeyPress(4, 300), 350, canceled = true),
        ), received)
    }

    @Test fun onlyTheSystemServerUidIsAccepted() {
        for (caller in listOf(0, 2000, 10_123, 1_001_000)) {
            uid = caller
            assertThrows(SecurityException::class.java) { ingress.onKey(4, true, 100, 100, false) }
        }
        assertTrue(queue.isEmpty())
    }

    @Test fun virtualDevicesAndImpossibleTimesAreIgnored() {
        ingress.onKey(-1, true, 100, 100, false)
        ingress.onKey(0, true, 100, 100, false)
        ingress.onKey(4, true, 0, 0, false)
        ingress.onKey(4, false, 100, 99, false)
        assertTrue(queue.isEmpty())
    }

    @Test fun closingDropsQueuedAndLaterInput() {
        ingress.onKey(4, true, 100, 100, false)
        ingress.close()
        ingress.onKey(4, false, 100, 180, false)
        assertEquals(1, queue.size)
        drain()
        assertTrue(received.isEmpty())
    }

    @Test fun aCanceledDownCannotStartAPress() {
        ingress.onKey(4, down = true, downTime = 100, eventTime = 100, canceled = true)
        assertTrue(queue.isEmpty())
    }

    private fun drain() {
        while (queue.isNotEmpty()) queue.removeFirst().run()
    }
}
