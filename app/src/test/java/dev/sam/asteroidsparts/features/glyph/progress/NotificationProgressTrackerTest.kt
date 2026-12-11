package dev.sam.asteroidsparts.features.glyph.progress

import org.junit.Test

class NotificationProgressTrackerTest {
    private fun signal(key: String = "a", current: Int = 25, maximum: Int = 100) =
        ProgressNotificationSignal(key, "example.transfer", current, maximum)

    private fun tracker() = NotificationProgressTracker("our.app").apply { connect(emptyList()) }

    @Test fun tracksDeterminateProgressIncludingZero() {
        val tracker = tracker()
        tracker.post(signal(current = 0))
        check(tracker.snapshot().selected?.percent == 0)
        tracker.post(signal(current = 65))
        check(tracker.snapshot().selected?.percent == 65)
        check(tracker.snapshot().activeCount == 1)
    }

    @Test fun acceptsNonPercentageRangesWithoutOverflow() {
        val tracker = tracker()
        tracker.post(signal(current = 1_500_000_000, maximum = 2_000_000_000))
        check(tracker.snapshot().selected?.percent == 75)
        check(tracker.snapshot().selected?.fraction == 0.75f)
    }

    @Test fun completionAndOverMaximumClearPreviousProgress() {
        val tracker = tracker()
        tracker.post(signal())
        tracker.post(signal(current = 100))
        check(tracker.snapshot().selected == null)
        tracker.post(signal())
        tracker.post(signal(current = 101))
        check(tracker.snapshot().activeCount == 0)
    }

    @Test fun invalidAndIndeterminateUpdatesClearPreviousProgress() {
        val tracker = tracker()
        for (invalid in listOf(signal(maximum = 0), signal(maximum = -1), signal(current = -1),
            signal().copy(indeterminate = true))) {
            tracker.post(signal())
            tracker.post(invalid)
            check(tracker.snapshot().selected == null)
        }
    }

    @Test fun ignoresOwnNotificationsCallsAndGroupSummaries() {
        val tracker = tracker()
        for (excluded in listOf(signal().copy(packageName = "our.app"), signal().copy(call = true),
            signal().copy(summary = true))) {
            tracker.post(signal())
            tracker.post(excluded)
            check(tracker.snapshot().activeCount == 0)
        }
    }

    @Test fun updatesDoNotChangeFirstActiveSelection() {
        val tracker = tracker()
        tracker.post(signal("a", 20))
        tracker.post(signal("b", 60))
        tracker.post(signal("a", 30))
        tracker.post(signal("b", 80))
        check(tracker.snapshot() == NotificationProgressSnapshot(2, NotificationProgress("a", 30, 100)))
        tracker.post(signal("a", 100))
        check(tracker.snapshot().selected == NotificationProgress("b", 80, 100))
    }

    @Test fun cancellationFallsBackAndLastRemovalClears() {
        val tracker = tracker()
        tracker.post(signal("a"))
        tracker.post(signal("b"))
        tracker.remove("a")
        check(tracker.snapshot().selected?.key == "b")
        tracker.remove("b")
        check(tracker.snapshot() == NotificationProgressSnapshot(0, null))
    }

    @Test fun reconnectRebuildsSnapshotAndIgnoresDisconnectedPosts() {
        val tracker = tracker()
        tracker.post(signal("old"))
        tracker.disconnect()
        tracker.post(signal("ignored"))
        check(tracker.snapshot().activeCount == 0)
        tracker.connect(listOf(signal("fresh", 42), signal("complete", 100)))
        check(tracker.snapshot() == NotificationProgressSnapshot(1, NotificationProgress("fresh", 42, 100)))
        tracker.connect(emptyList())
        check(tracker.snapshot().selected == null)
    }

    @Test fun restartedOperationJoinsBehindExistingOperation() {
        val tracker = tracker()
        tracker.post(signal("a"))
        tracker.post(signal("b"))
        tracker.post(signal("a", 100))
        tracker.post(signal("a", 5))
        check(tracker.snapshot().activeCount == 2)
        check(tracker.snapshot().selected?.key == "b")
    }
}
