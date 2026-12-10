package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationRule
import org.junit.Test

class EssentialNotificationTrackerTest {
    private val rule = EssentialNotificationRule("1", "Urgent chat", listOf("chat.app"), listOf("urgent"))
    private val rules = listOf(rule)
    private fun signal(key: String, text: String = "urgent") =
        EssentialNotificationSignal(key, "chat.app", "messages", listOf(text))
    private fun tracker() = EssentialNotificationTracker("own.app").apply { connect(emptyList()) }

    @Test fun existingNotificationsSeedOnConnect() {
        val tracker = tracker()
        tracker.connect(listOf(signal("a"), signal("b", "hello")))
        check(tracker.matchingKeys(rules) == setOf("a"))
    }

    @Test fun sameKeyUpdateReplacesPreviousMatch() {
        val tracker = tracker()
        tracker.post(signal("a")); tracker.post(signal("a"))
        check(tracker.matchingKeys(rules) == setOf("a"))
        tracker.post(signal("a", "hello"))
        check(tracker.matchingKeys(rules).isEmpty())
        tracker.post(signal("a", "URGENT"))
        check(tracker.matchingKeys(rules) == setOf("a"))
    }

    @Test fun dismissalClearsOnlyItsOwnKey() {
        val tracker = tracker()
        tracker.post(signal("a")); tracker.post(signal("b"))
        tracker.remove("a"); tracker.remove("unknown")
        check(tracker.matchingKeys(rules) == setOf("b"))
        tracker.remove("b")
        check(tracker.matchingKeys(rules).isEmpty())
    }

    @Test fun rulesCanChangeWithoutNewNotification() {
        val tracker = tracker()
        tracker.post(signal("a", "hello"))
        check(tracker.matchingKeys(rules).isEmpty())
        check(tracker.matchingKeys(listOf(rule.copy(keywords = emptyList()))) == setOf("a"))
        check(tracker.matchingKeys(emptyList()).isEmpty())
    }

    @Test fun excludedNotificationsCannotMatchAndUpdatesRemoveOldMatch() {
        val tracker = tracker()
        val all = listOf(rule.copy(apps = emptyList()))
        tracker.post(signal("a"))
        tracker.post(EssentialNotificationSignal("a", "chat.app", text = listOf("urgent"), summary = true))
        tracker.post(EssentialNotificationSignal("b", "own.app", text = listOf("urgent")))
        tracker.post(EssentialNotificationSignal("c", "chat.app", text = listOf("urgent"), call = true))
        tracker.post(EssentialNotificationSignal("d", "chat.app", text = listOf("urgent"), ongoing = true))
        check(tracker.matchingKeys(all).isEmpty())
    }

    @Test fun disconnectAndReconnectDiscardStaleKeys() {
        val tracker = tracker()
        tracker.post(signal("a")); tracker.disconnect(); tracker.post(signal("b"))
        check(tracker.matchingKeys(rules).isEmpty())
        tracker.connect(listOf(signal("c")))
        check(tracker.matchingKeys(rules) == setOf("c"))
        tracker.connect(emptyList())
        check(tracker.matchingKeys(rules).isEmpty())
    }

    @Test fun overlappingRulesDoNotDuplicateActiveKey() {
        val tracker = tracker()
        tracker.post(signal("a"))
        check(tracker.matchingKeys(rules + rule.copy(id = "2")) == setOf("a"))
    }
}
