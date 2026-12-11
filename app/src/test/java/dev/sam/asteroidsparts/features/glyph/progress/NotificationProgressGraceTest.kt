package dev.sam.asteroidsparts.features.glyph.progress

import org.junit.Test

class NotificationProgressGraceTest {
    private val a = NotificationProgress("a", 31, 100)
    private val b = NotificationProgress("b", 32, 100)

    @Test fun toleratesObservedReplacementGap() {
        val grace = NotificationProgressGrace()
        grace.removed(a, "a", 100)
        check(grace.resolve(null, true, 1_825) == a)
        check(grace.resolve(b, true, 1_826) == b)
        check(grace.deadlineMs == null)
    }
    @Test fun expiresWithoutExtendingOnUnrelatedEvents() {
        val grace = NotificationProgressGrace()
        grace.removed(a, "a", 100)
        grace.posted("other")
        grace.removed(null, "other", 1_000)
        check(grace.resolve(null, true, 2_099) == a)
        check(grace.resolve(null, true, 2_100) == null)
    }
    @Test fun explicitUpdateOfRemovedKeyClearsGrace() {
        val grace = NotificationProgressGrace()
        grace.removed(a, "a", 100)
        grace.posted("a")
        check(grace.resolve(null, true, 101) == null)
    }
    @Test fun policyBlockAndListenerResetDoNotRestoreStaleProgress() {
        val grace = NotificationProgressGrace()
        grace.removed(a, "a", 100)
        check(grace.resolve(null, false, 101) == null)
        check(grace.resolve(null, true, 102) == null)
        grace.removed(a, "a", 200)
        grace.reset()
        check(grace.resolve(null, true, 201) == null)
    }
    @Test fun activeSuccessorTakesPriorityWithoutGrace() {
        val grace = NotificationProgressGrace()
        grace.removed(a, "a", 100)
        check(grace.resolve(b, true, 101) == b)
        check(grace.resolve(null, true, 102) == null)
    }
}
