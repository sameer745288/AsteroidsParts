package dev.sam.asteroidsparts.features.glyph.audio.visualization

import org.junit.Assert.*
import org.junit.Test

class MusicRenderClockTest {
    @Test fun absoluteThirtyHzCadenceDoesNotAccumulateCallbackProcessingTime() {
        val clock = MusicRenderClock()
        var now = 0L
        repeat(300) {
            val due = clock.deadline(now)
            clock.rendered(due)
            now = due + 4 // Four ms handling does not shift the next deadline.
        }
        assertEquals(10004L, now)
        assertEquals(0L, clock.missedDeadlines)
        assertEquals(33L, clock.minimumIntervalMs)
        assertEquals(34L, clock.maximumIntervalMs)
    }

    @Test fun lateRenderingSkipsExpiredSlotsWithoutBacklog() {
        val clock = MusicRenderClock()
        assertEquals(34L, clock.deadline(0))
        clock.rendered(125)
        assertEquals(2L, clock.missedDeadlines)
        assertEquals(91L, clock.maximumLatenessMs)
        assertEquals(134L, clock.deadline(125))
    }

    @Test fun idleAndResumeDoNotCountSilenceAsMissedDeadlines() {
        val clock = MusicRenderClock()
        clock.rendered(0); clock.rendered(34)
        clock.idle()
        assertEquals(10034L, clock.deadline(10000))
        clock.rendered(10034)
        assertEquals(0L, clock.missedDeadlines)
        assertEquals(34L, clock.maximumIntervalMs)
    }
}
