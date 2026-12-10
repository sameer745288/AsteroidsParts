package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationRule
import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationTimeout
import org.junit.Test

class EssentialNotificationTimeoutTest {
    private val rules = listOf(EssentialNotificationRule("1", "Chat", listOf("chat.app")))
    private val timeout = EssentialNotificationTimeout.SECONDS_30
    private fun signal(key: String, posted: Long) =
        EssentialNotificationSignal(key, "chat.app", postedAtElapsedMillis = posted)

    @Test fun finiteDefaultAndUnknownSetting() {
        check(EssentialNotificationTimeout.restore(null) == EssentialNotificationTimeout.MINUTES_10)
        check(EssentialNotificationTimeout.restore("unknown") == EssentialNotificationTimeout.MINUTES_10)
        for (value in EssentialNotificationTimeout.entries) check(EssentialNotificationTimeout.restore(value.name) == value)
    }

    @Test fun expiresWithoutDismissingNotification() {
        val tracker = EssentialNotificationTracker("own.app")
        tracker.connect(listOf(signal("a", 1_000)))
        check(tracker.lighting(rules, timeout, 30_999) == EssentialLightingState(setOf("a"), 31_000))
        check(tracker.lighting(rules, timeout, 31_000) == EssentialLightingState(emptySet(), null))
        check(tracker.matchingKeys(rules) == setOf("a"))
    }

    @Test fun independentDeadlinesAndNewNotification() {
        val tracker = EssentialNotificationTracker("own.app")
        tracker.connect(listOf(signal("a", 1_000), signal("b", 20_000)))
        check(tracker.lighting(rules, timeout, 31_000) == EssentialLightingState(setOf("b"), 50_000))
        tracker.remove("b")
        check(tracker.lighting(rules, timeout, 31_000).keys.isEmpty())
        tracker.post(signal("c", 32_000))
        check(tracker.lighting(rules, timeout, 32_000) == EssentialLightingState(setOf("c"), 62_000))
    }

    @Test fun updateAndReconnectUseOriginalPostAge() {
        val tracker = EssentialNotificationTracker("own.app")
        tracker.connect(listOf(signal("a", -100_000)))
        check(tracker.lighting(rules, timeout, 10_000).keys.isEmpty())
        tracker.post(signal("a", 11_000))
        check(tracker.lighting(rules, timeout, 12_000) == EssentialLightingState(setOf("a"), 41_000))
        tracker.disconnect()
        check(tracker.lighting(rules, timeout, 12_000).keys.isEmpty())
        tracker.connect(listOf(signal("a", 11_000)))
        check(tracker.lighting(rules, timeout, 41_000).keys.isEmpty())
    }

    @Test fun ruleAndTimeoutChangesUseCurrentAge() {
        val tracker = EssentialNotificationTracker("own.app")
        tracker.connect(listOf(signal("a", 1_000)))
        check(tracker.lighting(emptyList(), timeout, 2_000).keys.isEmpty())
        check(tracker.lighting(rules, timeout, 32_000).keys.isEmpty())
        check(tracker.lighting(rules, EssentialNotificationTimeout.MINUTE_1, 32_000) == EssentialLightingState(setOf("a"), 61_000))
        check(tracker.lighting(rules, EssentialNotificationTimeout.UNLIMITED, 100_000) == EssentialLightingState(setOf("a"), null))
    }
}
