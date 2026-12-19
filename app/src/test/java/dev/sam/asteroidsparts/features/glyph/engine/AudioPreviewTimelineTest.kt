package dev.sam.asteroidsparts.features.glyph.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPreviewTimelineTest {
    @Test fun frameBoundariesFollowAudioPosition() {
        val clock = AudioPreviewTimeline(120)
        check(clock.advance(0) == 0)
        check(clock.advance(16) == null)
        check(clock.advance(17) == 1)
        check(clock.advance(33) == null)
        check(clock.advance(34) == 2)
        check(clock.advance(1000) == 60)
    }

    @Test fun lateTicksSkipAndClockJitterDoesNotRewind() {
        val clock = AudioPreviewTimeline(120)
        check(clock.advance(500) == 30)
        check(clock.advance(490) == null)
        check(clock.advance(500) == null)
        check(clock.advance(900) == 54)
    }

    @Test fun terminalFrameIsOffAndNeverReplays() {
        val clock = AudioPreviewTimeline(60)
        check(clock.advance(999) == 59)
        check(clock.advance(1000) == 60)
        check(clock.advance(1050) == null)
        check(clock.advance(999) == null)
    }

    @Test fun validatesDurationAndClampsExtremePosition() {
        check(runCatching { AudioPreviewTimeline(0) }.isFailure)
        check(runCatching { AudioPreviewTimeline(1801) }.isFailure)
        val clock = AudioPreviewTimeline(1800)
        check(clock.advance(-1) == 0)
        check(clock.advance(Int.MAX_VALUE) == 1800)
    }

    @Test fun loopingToneEndsAfterOnePassButJitterDoesNot() {
        assertTrue(AudioPreviewTimeline.restarted(6_200, 0))
        assertTrue(AudioPreviewTimeline.restarted(6_200, 40))
        assertFalse(AudioPreviewTimeline.restarted(6_200, 6_190))
        assertFalse(AudioPreviewTimeline.restarted(6_200, 6_200))
        assertFalse(AudioPreviewTimeline.restarted(-1, 0))
    }
}
