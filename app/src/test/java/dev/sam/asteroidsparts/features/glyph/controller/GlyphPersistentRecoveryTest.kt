package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import java.io.IOException

class GlyphPersistentRecoveryTest {
    private val frame = GlyphFrame.uniform(4095)
    private val source = GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS

    @Test fun recoversAfterTransportFailure() = runBlocking {
        withTimeout(5_000) {
            val coordinator = GlyphPlaybackCoordinator(MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3)))
            val events = Channel<String>(Channel.UNLIMITED)
            var attempts = 0
            val worker = launch {
                coordinator.maintainPersistentOutput({ events.trySend("failure") }) { _, _ ->
                    if (++attempts == 1) throw IOException("Lost transport")
                    events.send("hold")
                    try { awaitCancellation() } finally { events.trySend("clear") }
                }
            }
            try {
                coordinator.setPersistentFrame(source, frame)
                check(events.receive() == "failure")
                check(events.receive() == "hold")
                coordinator.setPersistentFrame(source, null)
                check(events.receive() == "clear")
                check(attempts == 2)
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun clearingRequestDuringBackoffCancelsRetry() = runBlocking {
        withTimeout(5_000) {
            val coordinator = GlyphPlaybackCoordinator(MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3)))
            val failures = Channel<Unit>(Channel.UNLIMITED)
            val worker = launch {
                coordinator.maintainPersistentOutput({ failures.trySend(Unit) }) { _, _ ->
                    throw IOException("Lost transport")
                }
            }
            try {
                coordinator.setPersistentFrame(source, frame)
                failures.receive()
                coordinator.setPersistentFrame(source, null)
                check(coordinator.play {} == GlyphPlaybackResult.Completed)
                check(withTimeoutOrNull(500) { failures.receive() } == null)
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun persistentFailureHasBoundedAttempts() = runBlocking {
        withTimeout(10_000) {
            val coordinator = GlyphPlaybackCoordinator(MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3)))
            val failures = Channel<Unit>(Channel.UNLIMITED)
            val worker = launch {
                coordinator.maintainPersistentOutput({ failures.trySend(Unit) }) { _, _ ->
                    throw IOException("Lost transport")
                }
            }
            try {
                coordinator.setPersistentFrame(source, frame)
                repeat(4) { failures.receive() }
                check(withTimeoutOrNull(500) { failures.receive() } == null)
                coordinator.setPersistentFrame(source, null)
                check(coordinator.play {} == GlyphPlaybackResult.Completed)
            } finally { worker.cancelAndJoin() }
        }
    }
}
