package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Test

class GlyphPersistentOwnershipTest {
    private val source = GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS
    private val a = GlyphFrame.uniform(100)
    private val b = GlyphFrame.uniform(200)

    @Test fun restoresLatestStateAfterTemporaryOutput() = runBlocking {
        withTimeout(5_000) {
            val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val coordinator = GlyphPlaybackCoordinator(policy)
            val events = Channel<String>(Channel.UNLIMITED)
            val cleanup = CompletableDeferred<Unit>()
            val allowCleanup = CompletableDeferred<Unit>()
            val worker = launch {
                coordinator.maintainPersistentOutput({ throw it }) { frames ->
                    val (_, frame, level) = frames.first()
                    events.send("hold:${frame.copyChannels()[0]}:$level")
                    try { awaitCancellation() } finally {
                        withContext(NonCancellable) {
                            if (frame === a) { cleanup.complete(Unit); allowCleanup.await() }
                            events.send("clear")
                        }
                    }
                }
            }
            try {
                coordinator.setPersistentFrame(source, a)
                check(events.receive() == "hold:100:3")
                val playing = CompletableDeferred<Unit>()
                val finish = CompletableDeferred<Unit>()
                val temporary = async { coordinator.tryPlay { playing.complete(Unit); finish.await() } }
                cleanup.await()
                check(!playing.isCompleted)
                coordinator.setPersistentFrame(source, b)
                policy.value = GlyphRuntimePolicy.Allowed(8)
                allowCleanup.complete(Unit)
                check(events.receive() == "clear")
                playing.await()
                check(coordinator.tryPlay { error("Busy event entered") } == null)
                finish.complete(Unit)
                check(temporary.await() == GlyphPlaybackResult.Completed)
                check(events.receive() == "hold:200:8")
                coordinator.setPersistentFrame(source, null)
                check(events.receive() == "clear")
            } finally { allowCleanup.complete(Unit); worker.cancelAndJoin() }
        }
    }

    @Test fun callReservationAndPolicyNeverRestoreRemovedFrame() = runBlocking {
        withTimeout(5_000) {
            val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val coordinator = GlyphPlaybackCoordinator(policy)
            val events = Channel<String>(Channel.UNLIMITED)
            val worker = launch {
                coordinator.maintainPersistentOutput({ throw it }) { frames ->
                    val (_, frame, level) = frames.first()
                    events.send("hold:${frame.copyChannels()[0]}:$level")
                    try { awaitCancellation() } finally { events.trySend("clear") }
                }
            }
            try {
                coordinator.setPersistentFrame(source, a)
                check(events.receive() == "hold:100:3")
                coordinator.withCallPriority {
                    check(coordinator.playCall { check(events.receive() == "clear") } == GlyphPlaybackResult.Completed)
                    coordinator.setPersistentFrame(source, null)
                    check(coordinator.playCall { check(events.tryReceive().isFailure) } == GlyphPlaybackResult.Completed)
                    check(coordinator.tryPlay { error("Call gap used") } == null)
                }
                coordinator.setPersistentFrame(source, b)
                check(events.receive() == "hold:200:3")
                policy.value = GlyphRuntimePolicy.Blocked.POWER_SAVE
                check(events.receive() == "clear")
                coordinator.setPersistentFrame(source, null)
                policy.value = GlyphRuntimePolicy.Allowed(8)
                coordinator.setPersistentFrame(source, a)
                check(events.receive() == "hold:100:8")
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun rawDiagnosticUsesSameOwnerAndRestoresPersistentOutput() = runBlocking {
        withTimeout(5_000) {
            val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val coordinator = GlyphPlaybackCoordinator(policy)
            val events = Channel<String>(Channel.UNLIMITED)
            val worker = launch {
                coordinator.maintainPersistentOutput({ throw it }) { _ ->
                    events.send("hold")
                    try { awaitCancellation() } finally { events.trySend("clear") }
                }
            }
            try {
                coordinator.setPersistentFrame(source, a)
                check(events.receive() == "hold")
                check(coordinator.playDiagnostic { check(events.receive() == "clear") } == GlyphPlaybackResult.Completed)
                check(events.receive() == "hold")
                policy.value = GlyphRuntimePolicy.Blocked.MASTER_DISABLED
                check(events.receive() == "clear")
                check(coordinator.playDiagnostic {} == GlyphPlaybackResult.Completed)
            } finally { worker.cancelAndJoin() }
        }
    }
}
