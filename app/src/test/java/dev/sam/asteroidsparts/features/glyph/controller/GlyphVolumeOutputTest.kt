package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.engine.holdGlyphFrames
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.volume.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class GlyphVolumeOutputTest {
    private val volume = GlyphPersistentSource.VOLUME_INDICATOR
    private class Harness {
        var now = 1000L
        val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
        val coordinator = GlyphPlaybackCoordinator(policy, nowMillis = { now })
        val events = Channel<GlyphFrame?>(Channel.UNLIMITED)
        val sessions = AtomicInteger()
        var reading = MediaVolumeReading(4, 0, 15)
        var callback: ((MediaVolumeEvent) -> Unit)? = null
        val source = object : MediaVolumeEventSource {
            override fun read() = reading
            override fun observe(onEvent: (MediaVolumeEvent) -> Unit): AutoCloseable {
                callback = onEvent
                return AutoCloseable { callback = null }
            }
        }
        val monitor = VolumeIndicatorMonitor(source, { now }, { frame, deadline ->
            coordinator.setPersistentFrame(GlyphPersistentSource.VOLUME_INDICATOR, frame, expiresAtMs = deadline)
        }).apply { update(true, true); start() }
        val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) { events.trySend(frame) }
            override fun clear() { events.trySend(null) }
        }
        suspend fun run() = coordinator.maintainPersistentOutput({ throw it }) {
            sessions.incrementAndGet()
            holdGlyphFrames(hardware, it, nowMillis = { now })
        }
        fun adjust(index: Int, mute: Boolean = false) {
            reading = reading.copy(current = index, muted = mute)
            callback?.invoke(MediaVolumeEvent.ADJUSTMENT)
        }
        suspend fun written(value: Int) {
            assertEquals(value, checkNotNull(events.receive()).copyChannels()[20])
        }
        suspend fun cleared() { assertNull(events.receive()) }
    }

    @Test fun volumeHasTheAgreedPriorityBelowEssentialAndAboveBothProgressSources() {
        assertEquals(listOf(GlyphPersistentSource.GLYPH_TORCH, GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS, volume,
            GlyphPersistentSource.NOTIFICATION_PROGRESS, GlyphPersistentSource.MEDIA_PROGRESS,
            GlyphPersistentSource.MUSIC_VISUALIZATION, GlyphPersistentSource.DIAGNOSTIC), GlyphPersistentSource.entries)
    }

    @Test fun repeatedAdjustmentsUseOneContinuousStreamAndExpireToLatestProgress() = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val job = launch { h.run() }
            try {
                h.coordinator.setPersistentFrame(GlyphPersistentSource.NOTIFICATION_PROGRESS, GlyphFrame.uniform(100))
                h.written(100)
                h.adjust(5); h.cleared(); h.written(4095)
                for (index in 6..12) { h.now += 50; h.adjust(index); h.written(4095) }
                assertEquals(2, h.sessions.get()) // One underlying stream, one volume stream.
                h.coordinator.setPersistentFrame(GlyphPersistentSource.NOTIFICATION_PROGRESS, GlyphFrame.uniform(200))
                h.now = h.monitor.deadlineMs!!; h.monitor.tick()
                h.cleared(); h.written(200)
                assertEquals(3, h.sessions.get())
            } finally { h.monitor.close(); job.cancelAndJoin() }
        }
    }

    @Test fun zeroAndMuteRestoreTheLatestUnderlyingFrameForEachNonMusicSource() = runBlocking {
        withTimeout(5000) {
            for (underlying in listOf(GlyphPersistentSource.NOTIFICATION_PROGRESS,
                GlyphPersistentSource.MEDIA_PROGRESS, GlyphPersistentSource.DIAGNOSTIC)) {
                val h = Harness(); val job = launch { h.run() }
                try {
                    h.coordinator.setPersistentFrame(underlying, GlyphFrame.uniform(100)); h.written(100)
                    h.adjust(6); h.cleared(); h.written(4095)
                    h.coordinator.setPersistentFrame(underlying, GlyphFrame.uniform(200))
                    h.adjust(0); h.cleared(); h.written(200)
                    assertNull(h.monitor.deadlineMs)
                    h.adjust(6); h.cleared(); h.written(4095)
                    h.coordinator.setPersistentFrame(underlying, GlyphFrame.uniform(300))
                    h.adjust(6, mute = true); h.cleared(); h.written(300)
                } finally { h.monitor.close(); job.cancelAndJoin() }
            }
        }
    }

    @Test fun zeroVolumeNeverRestoresAnOldMusicFrameAndFreshMusicCanResume() = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val job = launch { h.run() }
            val music = GlyphPersistentSource.MUSIC_VISUALIZATION
            try {
                h.coordinator.setPersistentFrame(music, GlyphFrame.uniform(100)); h.written(100)
                val before = h.coordinator.musicPresentationEpoch
                h.adjust(5); h.cleared(); h.written(4095)
                assertTrue(h.coordinator.musicPresentationEpoch > before)
                h.coordinator.setPersistentFrame(music, GlyphFrame.uniform(200)) // Hidden callbacks rejected.
                h.adjust(0); h.cleared()
                assertTrue(h.coordinator.canPresent(music))
                h.coordinator.setPersistentFrame(music, GlyphFrame.uniform(300)); h.written(300)
            } finally { h.monitor.close(); job.cancelAndJoin() }
        }
    }

    @Test fun essentialKeepsOwnershipAndHiddenVolumeExpiresWithoutReplay() = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val job = launch { h.run() }
            try {
                h.coordinator.setPersistentFrame(GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS, GlyphFrame.uniform(700))
                h.written(700)
                h.adjust(5); h.adjust(6)
                h.now = h.monitor.deadlineMs!!; h.monitor.tick()
                h.coordinator.setPersistentFrame(GlyphPersistentSource.MEDIA_PROGRESS, GlyphFrame.uniform(200))
                h.coordinator.setPersistentFrame(GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS, null)
                h.cleared(); h.written(200)
                assertEquals(2, h.sessions.get())
            } finally { h.monitor.close(); job.cancelAndJoin() }
        }
    }

    @Test fun callsAndTemporaryAnimationsWinAndExpiredVolumeCannotReplayEvenBeforeTimerRuns() = runBlocking {
        withTimeout(5000) {
            for (call in listOf(true, false)) {
                val h = Harness(); val job = launch { h.run() }
                try {
                    h.adjust(5); h.written(4095)
                    val action: suspend () -> Unit = {
                        h.cleared()
                        h.adjust(6) // Remains hidden; a real adjustment still sets a bounded deadline.
                        h.coordinator.setPersistentFrame(GlyphPersistentSource.MEDIA_PROGRESS, GlyphFrame.uniform(200))
                        h.now = h.monitor.deadlineMs!! + 1 // Deliberately don't invoke monitor.tick().
                    }
                    if (call) h.coordinator.withCallPriority { h.coordinator.playCall { action() } }
                    else h.coordinator.play { action() }
                    h.written(200)
                    h.monitor.tick()
                } finally { h.monitor.close(); job.cancelAndJoin() }
            }
        }
    }

    @Test fun unexpiredVolumeResumesAfterTemporaryPreemptionWithItsOriginalDeadline() = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val job = launch { h.run() }
            try {
                h.adjust(5); h.written(4095)
                val deadline = h.monitor.deadlineMs
                h.coordinator.play { h.cleared(); h.now += 100 }
                h.written(4095)
                assertEquals(deadline, h.monitor.deadlineMs)
                h.now = deadline!!; h.monitor.tick(); h.cleared()
            } finally { h.monitor.close(); job.cancelAndJoin() }
        }
    }

    @Test fun policyBlockingClearsAndRestorationNeedsANewAdjustment() = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val job = launch { h.run() }
            try {
                h.adjust(5); h.written(4095)
                h.policy.value = GlyphRuntimePolicy.Blocked.POWER_SAVE
                h.monitor.update(true, false); h.cleared()
                h.reading = h.reading.copy(current = 8)
                h.policy.value = GlyphRuntimePolicy.Allowed(3); h.monitor.update(true, true)
                h.coordinator.setPersistentFrame(GlyphPersistentSource.NOTIFICATION_PROGRESS, GlyphFrame.uniform(200))
                h.written(200) // A stale volume lease would win over this frame.
                h.adjust(9); h.cleared(); h.written(4095)
            } finally { h.monitor.close(); job.cancelAndJoin() }
        }
    }

    @Test fun expiredDeliveryAfterSlowTransportAcquisitionDoesNotWriteButStillCleansUp() = runBlocking {
        var writes = 0; var clears = 0
        val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) { writes++ }
            override fun clear() { clears++ }
        }
        holdGlyphFrames(hardware, flowOf(GlyphPersistentOutput(volume, GlyphFrame.uniform(4095), 3, 1500)),
            nowMillis = { 1600 })
        assertEquals(0, writes); assertEquals(1, clears)
    }

    @Test fun sharedBoundedRecoveryUsesTheLatestUnexpiredVolumeRequest() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            val failures = Channel<Unit>(Channel.UNLIMITED)
            var sessions = 0
            val job = launch {
                h.coordinator.maintainPersistentOutput({ failures.trySend(Unit) }) { frames ->
                    val first = sessions++ == 0
                    val hardware = object : GlyphHardware {
                        override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                            if (first) throw IOException("first transport failed")
                            h.hardware.render(frame, brightnessLevel)
                        }
                        override fun clear() = h.hardware.clear()
                    }
                    holdGlyphFrames(hardware, frames, nowMillis = { h.now })
                }
            }
            try {
                h.adjust(5); failures.receive(); h.cleared()
                h.now += 100; h.adjust(8)
                assertArrayEquals(MediaVolumeReading(8, 0, 15).frame().copyChannels(),
                    checkNotNull(h.events.receive()).copyChannels())
                assertEquals(2, sessions)
                h.now = h.monitor.deadlineMs!!; h.monitor.tick(); h.cleared()
            } finally { h.monitor.close(); job.cancelAndJoin() }
        }
    }

    @Test fun hardwareFailureAndCancellationAlwaysClearVolumeBeforeReleasingOwnership() = runBlocking {
        var clears = 0
        val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) { throw IOException("transport") }
            override fun clear() { clears++ }
        }
        try {
            holdGlyphFrames(hardware, flowOf(GlyphPersistentOutput(volume, GlyphFrame.uniform(4095), 3)))
            fail("failure expected")
        } catch (_: IOException) { assertEquals(1, clears) }
        val h = Harness(); val job = launch { h.run() }
        try { h.adjust(6); h.written(4095) }
        finally { job.cancelAndJoin() }
        h.cleared()
    }
}
