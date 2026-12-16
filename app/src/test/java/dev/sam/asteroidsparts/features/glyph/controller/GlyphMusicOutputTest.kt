package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.engine.GlyphStreamMetrics
import dev.sam.asteroidsparts.features.glyph.engine.holdGlyphFrames
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GlyphMusicOutputTest {
    private val music = GlyphPersistentSource.MUSIC_VISUALIZATION
    private class Harness {
        val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
        val coordinator = GlyphPlaybackCoordinator(policy)
        val events = Channel<String>(Channel.UNLIMITED)
        val metrics = GlyphStreamMetrics()
        val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                events.trySend("write:${frame.copyChannels()[0]}:$brightnessLevel")
            }
            override fun clear() { events.trySend("clear") }
        }
        suspend fun run() = coordinator.maintainPersistentOutput({ throw it }) {
            events.send("session")
            holdGlyphFrames(hardware, it, metrics)
        }
        fun music(level: Int) = coordinator.setPersistentFrame(
            GlyphPersistentSource.MUSIC_VISUALIZATION, GlyphFrame.uniform(level))
    }

    @Test fun priorityIsBelowMediaProgressAndAbovePersistentDiagnostics() {
        assertEquals(listOf(
            GlyphPersistentSource.GLYPH_TORCH, GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS, GlyphPersistentSource.VOLUME_INDICATOR,
            GlyphPersistentSource.NOTIFICATION_PROGRESS,
            GlyphPersistentSource.MEDIA_PROGRESS, music, GlyphPersistentSource.DIAGNOSTIC,
        ), GlyphPersistentSource.entries)
    }

    @Test fun briefPreemptionIsRememberedEvenWithoutAFlowCollector() = runBlocking {
        val h = Harness()
        val before = h.coordinator.musicPresentationEpoch
        h.coordinator.play {}
        assertTrue(h.coordinator.canPresent(music))
        assertTrue(h.coordinator.musicPresentationEpoch > before)
    }

    @Test fun changedMusicFramesStreamInOneSessionAndEqualContentsAreSkipped() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            val job = launch { h.run() }
            try {
                h.music(100)
                assertEquals("session", h.events.receive())
                assertEquals("write:100:3", h.events.receive())
                h.music(100)
                assertNull(withTimeoutOrNull(80) { h.events.receive() })
                h.music(200)
                assertEquals("write:200:3", h.events.receive())
                assertEquals(1L, h.metrics.sessions.get())
                assertEquals(2L, h.metrics.writes.get())
                h.music(0)
                assertEquals("clear", h.events.receive())
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun eachHigherPersistentSourceDiscardsMusicAndRestoresOnlyFreshMusic() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            val job = launch { h.run() }
            try {
                for (source in GlyphPersistentSource.entries.takeWhile { it != music }.filter { it != GlyphPersistentSource.GLYPH_TORCH }) {
                    h.music(100)
                    assertEquals("session", h.events.receive())
                    assertEquals("write:100:3", h.events.receive())
                    h.coordinator.setPersistentFrame(source, GlyphFrame.uniform(300))
                    assertEquals("clear", h.events.receive())
                    assertEquals("session", h.events.receive())
                    assertEquals("write:300:3", h.events.receive())
                    assertFalse(h.coordinator.canPresent(music))
                    h.music(200) // A queued callback during preemption cannot retain a pulse.
                    h.coordinator.setPersistentFrame(source, null)
                    assertEquals("clear", h.events.receive())
                    assertTrue(h.coordinator.canPresent(music))
                    assertNull(withTimeoutOrNull(60) { h.events.receive() })
                    h.music(400)
                    assertEquals("session", h.events.receive())
                    assertEquals("write:400:3", h.events.receive())
                    h.coordinator.setPersistentFrame(music, null)
                    assertEquals("clear", h.events.receive())
                }
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun optInOffMusicFramesStayInOneStreamUntilExplicitLeaseRemoval() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            val job = launch { h.run() }
            try {
                h.music(100); h.events.receive(); h.events.receive()
                h.coordinator.setPersistentFrame(music, GlyphFrame.Off, keepOff = true)
                assertEquals("write:0:3", h.events.receive())
                h.coordinator.setPersistentFrame(music, GlyphFrame.Off, keepOff = true)
                assertNull(withTimeoutOrNull(80) { h.events.receive() })
                h.music(200)
                assertEquals("write:200:3", h.events.receive())
                assertEquals(1L, h.metrics.sessions.get())
                h.coordinator.setPersistentFrame(music, null, releaseReason = "sustained_inactivity")
                assertEquals("clear", h.events.receive())
                assertEquals("sustained_inactivity", h.coordinator.musicCloseReason())
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun blankMusicLeaseStillYieldsImmediatelyToCallsAndHigherSources() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            val job = launch { h.run() }
            try {
                h.coordinator.setPersistentFrame(music, GlyphFrame.Off, keepOff = true)
                assertEquals("session", h.events.receive())
                assertEquals("write:0:3", h.events.receive())
                h.coordinator.withCallPriority {
                    h.coordinator.playCall {
                        assertEquals("clear", h.events.receive())
                        assertEquals("call_preemption", h.coordinator.musicCloseReason())
                    }
                }
                assertNull(withTimeoutOrNull(80) { h.events.receive() })
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun transientAnimationClearsMusicAndDoesNotRestoreOldPulse() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            val job = launch { h.run() }
            try {
                h.music(100); h.events.receive(); h.events.receive()
                assertEquals(GlyphPlaybackResult.Completed, h.coordinator.play {
                    assertEquals("clear", h.events.receive())
                    assertFalse(h.coordinator.canPresent(music))
                    h.music(200)
                })
                assertTrue(h.coordinator.canPresent(music))
                assertNull(withTimeoutOrNull(80) { h.events.receive() })
                h.music(300)
                assertEquals("session", h.events.receive())
                assertEquals("write:300:3", h.events.receive())
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun callReservationBlocksMusicAcrossGapsAndCancellationReleasesIt() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            val job = launch { h.run() }
            try {
                h.music(100); h.events.receive(); h.events.receive()
                val reserved = CompletableDeferred<Unit>()
                val call = launch {
                    h.coordinator.withCallPriority {
                        h.coordinator.playCall { assertEquals("clear", h.events.receive()) }
                        reserved.complete(Unit)
                        awaitCancellation()
                    }
                }
                reserved.await()
                assertFalse(h.coordinator.canPresent(music))
                h.music(200)
                call.cancelAndJoin()
                assertTrue(h.coordinator.canPresent(music))
                assertNull(withTimeoutOrNull(80) { h.events.receive() })
                h.music(300)
                assertEquals("session", h.events.receive())
                assertEquals("write:300:3", h.events.receive())
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun brightnessChangeReopensWithNewLevelAndPolicyBlockClears() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            val job = launch { h.run() }
            try {
                h.music(4095); h.events.receive()
                assertEquals("write:4095:3", h.events.receive())
                h.policy.value = GlyphRuntimePolicy.Allowed(8)
                assertEquals("clear", h.events.receive())
                assertEquals("session", h.events.receive())
                assertEquals("write:4095:8", h.events.receive())
                h.policy.value = GlyphRuntimePolicy.Blocked.POWER_SAVE
                assertEquals("clear", h.events.receive())
                assertFalse(h.coordinator.canPresent(music))
                h.coordinator.setPersistentFrame(music, null) // Monitor's policy cleanup is allowed even when blocked.
                h.policy.value = GlyphRuntimePolicy.Allowed(3)
                assertNull(withTimeoutOrNull(80) { h.events.receive() })
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun slowHardwareReceivesLatestFrameWithoutAnUnboundedBacklog() = runBlocking {
        withTimeout(5000) {
            val unblock = CountDownLatch(1)
            val began = CompletableDeferred<Unit>()
            val sent = CompletableDeferred<Unit>()
            val writes = Channel<Int>(Channel.UNLIMITED)
            val metrics = GlyphStreamMetrics()
            val hardware = object : GlyphHardware {
                override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                    val value = frame.copyChannels()[0]
                    if (value == 1) {
                        began.complete(Unit)
                        check(unblock.await(3, TimeUnit.SECONDS))
                    }
                    writes.trySend(value)
                }
                override fun clear() { writes.trySend(0) }
            }
            val frames = flow {
                emit(GlyphPersistentOutput(music, GlyphFrame.uniform(1), 3))
                began.await()
                for (value in 2..500) emit(GlyphPersistentOutput(music, GlyphFrame.uniform(value), 3))
                sent.complete(Unit)
                awaitCancellation()
            }
            val job = launch { holdGlyphFrames(hardware, frames, metrics) }
            try {
                sent.await()
                unblock.countDown()
                assertEquals(1, writes.receive())
                assertEquals(500, writes.receive())
                assertEquals(500L, metrics.offered.get())
                assertEquals(2L, metrics.writes.get())
                assertEquals(498L, metrics.conflated.get())
                assertEquals(0L, metrics.cancelled.get())
            } finally { unblock.countDown(); job.cancelAndJoin() }
            assertEquals(0, writes.receive())
        }
    }

    @Test fun hardwareFailureClearsAndExistingCoordinatorRetryUsesLatestMusicFrame() = runBlocking {
        withTimeout(5000) {
            val h = Harness()
            var attempts = 0
            val failures = Channel<Unit>(Channel.UNLIMITED)
            val job = launch {
                h.coordinator.maintainPersistentOutput({ failures.trySend(Unit) }) { frames ->
                    attempts++
                    if (attempts == 1) {
                        holdGlyphFrames(object : GlyphHardware {
                            override fun render(frame: GlyphFrame, brightnessLevel: Int) { throw IOException("binder") }
                            override fun clear() { h.events.trySend("failed-clear") }
                        }, frames)
                    } else holdGlyphFrames(h.hardware, frames)
                }
            }
            try {
                h.music(100)
                failures.receive()
                assertEquals("failed-clear", h.events.receive())
                h.music(200)
                assertEquals("write:200:3", h.events.receive())
                assertEquals(2, attempts)
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun pendingCancellationIsCountedSeparatelyFromSlowConsumerConflation() = runBlocking {
        withTimeout(5000) {
            val unblock = CountDownLatch(1)
            val began = CompletableDeferred<Unit>()
            val pending = CompletableDeferred<Unit>()
            val metrics = GlyphStreamMetrics()
            val hardware = object : GlyphHardware {
                override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                    began.complete(Unit)
                    check(unblock.await(3, TimeUnit.SECONDS))
                }
                override fun clear() {}
            }
            val stream = flow {
                emit(GlyphPersistentOutput(music, GlyphFrame.uniform(1), 3))
                began.await()
                emit(GlyphPersistentOutput(music, GlyphFrame.uniform(2), 3))
                pending.complete(Unit)
                awaitCancellation()
            }
            val job = launch { holdGlyphFrames(hardware, stream, metrics) }
            try {
                pending.await()
                job.cancel()
            } finally { unblock.countDown(); job.cancelAndJoin() }
            assertEquals(2L, metrics.offered.get())
            assertEquals(1L, metrics.writes.get())
            assertEquals(0L, metrics.conflated.get())
            assertEquals(1L, metrics.cancelled.get())
        }
    }

    @Test fun writeStatisticsReportCompletedCallsAndPeakLatency() {
        val metrics = GlyphStreamMetrics()
        metrics.recordWrite(1000000)
        metrics.recordWrite(5000000)
        assertEquals(2L, metrics.writes.get())
        assertEquals(6000000L, metrics.writeNanos.get())
        assertEquals(5000000L, metrics.peakWriteNanos.get())
        assertEquals(0L, metrics.opened.get()) // Stream writes alone do not pretend a Binder was opened.
    }
}
