package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackCoordinator
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackResult
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationRule
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test

class EssentialNotificationOutputTest {
    private val rules = listOf(EssentialNotificationRule("1", "Chat", listOf("chat.app")))
    private fun signal(key: String) = EssentialNotificationSignal(key, "chat.app")

    @Test fun onlyRightStripLightsAndMultipleMatchesShareFrame() {
        check(essentialNotificationFrame(emptySet()) == null)
        val frame = checkNotNull(essentialNotificationFrame(setOf("a")))
        check(frame === essentialNotificationFrame(setOf("a", "b")))
        check(frame.copyChannels().contentEquals(IntArray(Phone3aGlyphProfile.CHANNEL_COUNT) {
            if (it in 20..30) Phone3aGlyphProfile.FRAME_MAX else 0
        }))
    }

    @Test fun trackerDrivesFirstAndLastMatchAndRestoresAfterAnimation() = runBlocking {
        withTimeout(5_000) {
            val tracker = EssentialNotificationTracker("own.app")
            val coordinator = GlyphPlaybackCoordinator(MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3)))
            val events = Channel<String>(Channel.UNLIMITED)
            val worker = launch {
                coordinator.maintainPersistentOutput({ throw it }) { frames ->
                    val (_, frame, level) = frames.first()
                    check(frame === essentialNotificationFrame(setOf("expected")))
                    events.send("hold:$level")
                    try { awaitCancellation() } finally { events.trySend("clear") }
                }
            }
            fun refresh() = coordinator.setPersistentFrame(GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS,
                essentialNotificationFrame(tracker.matchingKeys(rules)))
            try {
                tracker.connect(listOf(signal("a"))); refresh()
                check(events.receive() == "hold:3")
                tracker.post(signal("b")); refresh()
                tracker.remove("a"); refresh()
                check(withTimeoutOrNull(100) { events.receive() } == null)
                check(coordinator.tryPlay { check(events.receive() == "clear") } == GlyphPlaybackResult.Completed)
                check(events.receive() == "hold:3")
                tracker.remove("b"); refresh()
                check(events.receive() == "clear")
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun ruleChangesAndDisconnectClearPersistentRequest() {
        val tracker = EssentialNotificationTracker("own.app")
        tracker.connect(listOf(signal("a")))
        check(essentialNotificationFrame(tracker.matchingKeys(rules)) != null)
        check(essentialNotificationFrame(tracker.matchingKeys(emptyList())) == null)
        check(essentialNotificationFrame(tracker.matchingKeys(rules)) != null)
        tracker.disconnect()
        check(essentialNotificationFrame(tracker.matchingKeys(rules)) == null)
        tracker.connect(listOf(signal("b")))
        check(essentialNotificationFrame(tracker.matchingKeys(rules)) != null)
    }

    @Test fun policyBlocksOutputAndCallCannotRestoreDismissedNotification() = runBlocking {
        withTimeout(5_000) {
            val tracker = EssentialNotificationTracker("own.app")
            val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Blocked.POWER_SAVE)
            val coordinator = GlyphPlaybackCoordinator(policy)
            val events = Channel<String>(Channel.UNLIMITED)
            val worker = launch {
                coordinator.maintainPersistentOutput({ throw it }) { frames ->
                    val level = frames.first().brightness
                    events.send("hold:$level")
                    try { awaitCancellation() } finally { events.trySend("clear") }
                }
            }
            fun refresh() = coordinator.setPersistentFrame(GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS,
                essentialNotificationFrame(tracker.matchingKeys(rules)))
            try {
                tracker.connect(listOf(signal("a"))); refresh()
                check(withTimeoutOrNull(100) { events.receive() } == null)
                policy.value = GlyphRuntimePolicy.Allowed(3)
                check(events.receive() == "hold:3")
                policy.value = GlyphRuntimePolicy.Blocked.MASTER_DISABLED
                check(events.receive() == "clear")
                policy.value = GlyphRuntimePolicy.Allowed(5)
                check(events.receive() == "hold:5")
                coordinator.withCallPriority {
                    check(coordinator.playCall { check(events.receive() == "clear") } == GlyphPlaybackResult.Completed)
                    tracker.remove("a"); refresh()
                }
                check(withTimeoutOrNull(100) { events.receive() } == null)
                tracker.post(signal("b")); refresh()
                check(events.receive() == "hold:5")
                tracker.disconnect(); refresh()
                check(events.receive() == "clear")
            } finally { worker.cancelAndJoin() }
        }
    }
}
