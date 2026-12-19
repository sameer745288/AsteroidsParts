package dev.sam.assistkey

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers rom/assistkey/policy, which runs inside system_server. */
class KeyPressGrantTest {
    private val grant = KeyPressGrant(2_500)

    @Test fun nothingRunsWithoutAKeyRelease() {
        assertFalse(grant.take(0))
        assertFalse(grant.take(Long.MAX_VALUE))
    }

    @Test fun oneReleaseAllowsOneRequest() {
        grant.allow(1_000)
        assertTrue(grant.take(1_001))
        assertFalse(grant.take(1_002))
    }

    @Test fun twoReleasesDoNotAddUp() {
        grant.allow(1_000)
        grant.allow(1_200)
        assertTrue(grant.take(1_300))
        assertFalse(grant.take(1_300))
    }

    @Test fun theLimitIsInclusiveAndALateRequestUsesUpTheGrant() {
        grant.allow(1_000)
        assertTrue(grant.take(3_500))
        grant.allow(1_000)
        assertFalse(grant.take(3_501))
        assertFalse(grant.take(1_001))
    }

    @Test fun endingTheSessionRevokesAnUnusedRelease() {
        grant.allow(1_000)
        grant.revoke()
        assertFalse(grant.take(1_001))
    }

    @Test fun competingRequestsCannotShareOneRelease() {
        repeat(200) {
            grant.allow(1_000)
            val start = CountDownLatch(1)
            val accepted = AtomicInteger()
            val callers = List(4) {
                thread {
                    start.await()
                    if (grant.take(1_001)) accepted.incrementAndGet()
                }
            }
            start.countDown()
            callers.forEach { it.join() }
            assertEquals(1, accepted.get())
        }
    }
}
