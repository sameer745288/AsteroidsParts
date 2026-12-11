package dev.sam.asteroidsparts.features.glyph.progress

import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackCoordinator
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackResult
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.engine.holdGlyphFrames
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class NotificationProgressOutputTest {
    private val progress = GlyphPersistentSource.NOTIFICATION_PROGRESS
    private val essential = GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS
    private fun frame(percent: Int, direction: GlyphFillDirection = GlyphFillDirection.FORWARD) =
        checkNotNull(notificationProgressFrame(NotificationProgress("transfer", percent, 100), GlyphStrip.RIGHT, direction))

    @Test fun usesExistingRightStripAndDirection() {
        val max = Phone3aGlyphProfile.FRAME_MAX
        check(notificationProgressFrame(null, GlyphStrip.RIGHT, GlyphFillDirection.FORWARD) == null)
        check(frame(0).copyChannels().all { it == 0 })
        check(frame(50).copyChannels().contentEquals(IntArray(36) { if (it in 20..25) max else 0 }))
        check(frame(50, GlyphFillDirection.REVERSE).copyChannels().contentEquals(
            IntArray(36) { if (it in 25..30) max else 0 }))
    }

    @Test fun selectedStripAndDirectionDetermineEveryPhysicalChannel() {
        val max = Phone3aGlyphProfile.FRAME_MAX
        val value = NotificationProgress("transfer", 50, 100)
        val expected = mapOf(
            GlyphStrip.UPPER_LEFT to (0..9 to 10..19),
            GlyphStrip.RIGHT to (20..25 to 25..30),
            GlyphStrip.LOWER_LEFT to (31..33 to 33..35),
        )
        expected.forEach { (strip, ranges) ->
            GlyphFillDirection.entries.forEach { direction ->
                val lit = if (direction == GlyphFillDirection.FORWARD) ranges.first else ranges.second
                val actual = checkNotNull(notificationProgressFrame(value, strip, direction)).copyChannels()
                check(actual.contentEquals(IntArray(36) { if (it in lit) max else 0 }))
            }
        }
    }

    private class Harness {
        val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
        val controller = GlyphPlaybackCoordinator(policy)
        val events = Channel<String>(Channel.UNLIMITED)
        private val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                events.trySend("render:${frame.copyChannels().count { it != 0 }}:$brightnessLevel")
            }
            override fun clear() { events.trySend("clear") }
        }
        suspend fun runOutput() = controller.maintainPersistentOutput({ throw it }) { frames ->
            events.send("open")
            holdGlyphFrames(hardware, frames)
        }
    }

    @Test fun frameUpdatesStayInOneSessionAndIdenticalFramesAreSkipped() = runBlocking {
        withTimeout(5_000) {
            val h = Harness()
            val job = launch { h.runOutput() }
            try {
                h.controller.setPersistentFrame(progress, frame(20))
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:2:3")
                h.controller.setPersistentFrame(progress, frame(21))
                check(withTimeoutOrNull(100) { h.events.receive() } == null)
                h.controller.setPersistentFrame(progress, frame(60))
                check(h.events.receive() == "render:7:3")
                h.controller.setPersistentFrame(progress, null)
                check(h.events.receive() == "clear")
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun stripChangesStreamWithoutReopeningHardware() = runBlocking {
        withTimeout(5_000) {
            val h = Harness()
            val job = launch { h.runOutput() }
            try {
                val value = NotificationProgress("transfer", 50, 100)
                fun selectStrip(strip: GlyphStrip) = h.controller.setPersistentFrame(progress,
                    notificationProgressFrame(value, strip, GlyphFillDirection.FORWARD))
                selectStrip(GlyphStrip.RIGHT)
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:6:3")
                selectStrip(GlyphStrip.UPPER_LEFT)
                check(h.events.receive() == "render:10:3")
                selectStrip(GlyphStrip.LOWER_LEFT)
                check(h.events.receive() == "render:3:3")
                h.controller.setPersistentFrame(progress, null)
                check(h.events.receive() == "clear")
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun essentialWinsAndLatestProgressReturnsAfterClear() = runBlocking {
        withTimeout(5_000) {
            val h = Harness()
            val job = launch { h.runOutput() }
            try {
                h.controller.setPersistentFrame(progress, frame(20))
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:2:3")
                h.controller.setPersistentFrame(essential, GlyphFrame.uniform(100))
                check(h.events.receive() == "clear")
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:36:3")
                h.controller.setPersistentFrame(progress, frame(80))
                check(withTimeoutOrNull(100) { h.events.receive() } == null)
                h.controller.setPersistentFrame(essential, null)
                check(h.events.receive() == "clear")
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:9:3")
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun callsAndPolicyReleaseHardwareAndRestoreLatestProgress() = runBlocking {
        withTimeout(5_000) {
            val h = Harness()
            val job = launch { h.runOutput() }
            try {
                h.controller.setPersistentFrame(progress, frame(20))
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:2:3")
                h.controller.withCallPriority {
                    check(h.controller.playCall { check(h.events.receive() == "clear") } == GlyphPlaybackResult.Completed)
                    h.controller.setPersistentFrame(progress, frame(70))
                    check(withTimeoutOrNull(100) { h.events.receive() } == null)
                }
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:8:3")
                h.policy.value = GlyphRuntimePolicy.Blocked.POWER_SAVE
                check(h.events.receive() == "clear")
                h.controller.setPersistentFrame(progress, null)
                h.policy.value = GlyphRuntimePolicy.Allowed(3)
                check(withTimeoutOrNull(100) { h.events.receive() } == null)
            } finally { job.cancelAndJoin() }
        }
    }
    @Test fun mediaRestoresLatestFrameAfterTransferAndEssentialPriority() = runBlocking {
        withTimeout(5_000) {
            val h = Harness()
            val media = GlyphPersistentSource.MEDIA_PROGRESS
            val job = launch { h.runOutput() }
            try {
                h.controller.setPersistentFrame(media, frame(20))
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:2:3")
                h.controller.setPersistentFrame(progress, frame(50))
                check(h.events.receive() == "clear")
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:6:3")
                h.controller.setPersistentFrame(essential, GlyphFrame.uniform(100))
                check(h.events.receive() == "clear")
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:36:3")
                h.controller.setPersistentFrame(media, frame(80))
                h.controller.setPersistentFrame(progress, null)
                check(withTimeoutOrNull(100) { h.events.receive() } == null)
                h.controller.setPersistentFrame(essential, null)
                check(h.events.receive() == "clear")
                check(h.events.receive() == "open")
                check(h.events.receive() == "render:9:3")
                h.controller.setPersistentFrame(media, null)
                check(h.events.receive() == "clear")
            } finally { job.cancelAndJoin() }
        }
    }
}
