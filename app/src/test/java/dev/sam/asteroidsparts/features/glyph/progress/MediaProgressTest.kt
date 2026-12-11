package dev.sam.asteroidsparts.features.glyph.progress

import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import org.junit.Test

class MediaProgressTest {
    private val anchor = MediaProgress(20_000, 100_000, 5_000, 1f, true)

    @Test fun advancesUsingElapsedTime() {
        check(anchor.fraction(15_000) == 0.3f)
    }
    @Test fun respectsPlaybackSpeed() {
        check(anchor.copy(speed = 2f).fraction(15_000) == 0.4f)
    }
    @Test fun ignoresPausedOrInvalidPlayback() {
        check(anchor.copy(playing = false).fraction(15_000) == null)
        check(anchor.copy(positionMs = -1).fraction(15_000) == null)
        check(anchor.copy(durationMs = 0).fraction(15_000) == null)
        check(anchor.copy(speed = Float.NaN).fraction(15_000) == null)
        check(anchor.copy(speed = 0f).fraction(15_000) == null)
    }
    @Test fun unknownOrFutureTimestampUsesReportedPosition() {
        check(anchor.copy(updatedAtMs = 0).fraction(15_000) == 0.2f)
        check(anchor.fraction(4_000) == 0.2f)
    }
    @Test fun seekOrNewTrackUsesNewAnchor() {
        check(anchor.copy(positionMs = 70_000, updatedAtMs = 15_000).fraction(15_000) == 0.7f)
        check(anchor.copy(positionMs = 0, durationMs = 60_000, updatedAtMs = 15_000).fraction(15_000) == 0f)
    }
    @Test fun clearsAtEndOfTrack() {
        check(anchor.fraction(85_000) == null)
        check(anchor.fraction(90_000) == null)
    }
    @Test fun mediaHasLowerPriorityThanEssentialAndTransferProgress() {
        check(GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS.ordinal < GlyphPersistentSource.MEDIA_PROGRESS.ordinal)
        check(GlyphPersistentSource.NOTIFICATION_PROGRESS.ordinal < GlyphPersistentSource.MEDIA_PROGRESS.ordinal)
        check(GlyphPersistentSource.MEDIA_PROGRESS.ordinal < GlyphPersistentSource.DIAGNOSTIC.ordinal)
    }
    @Test fun refreshesNearLedBoundaryRatherThanEverySecond() {
        val media = MediaProgress(4_000, 100_000, 5_000, 1f, true)
        check(media.nextRefreshDelayMs(5_000, 10) == 1_001L)
        check(media.copy(speed = 2f).nextRefreshDelayMs(5_000, 10) == 501L)
        check(anchor.nextRefreshDelayMs(15_000, 5) == 5_000L)
    }
    @Test fun refreshesAtCompletionAndStopsUnknownOrPausedAnchors() {
        val nearEnd = MediaProgress(99_500, 100_000, 5_000, 1f, true)
        check(nearEnd.nextRefreshDelayMs(5_000, 10) == 501L)
        check(nearEnd.nextRefreshDelayMs(5_500, 10) == null)
        check(anchor.copy(updatedAtMs = 0).nextRefreshDelayMs(15_000, 10) == null)
        check(anchor.copy(playing = false).nextRefreshDelayMs(15_000, 10) == null)
    }
}
