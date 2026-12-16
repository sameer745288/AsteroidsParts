package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import org.junit.Test
import java.io.IOException

class GlyphTorchTest {
    private val torch = GlyphPersistentSource.GLYPH_TORCH
    private val essential = GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS
    private val music = GlyphPersistentSource.MUSIC_VISUALIZATION

    private class Harness(duration: Long = 60_000L) {
        var now = 1000L
        val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
        val coordinator = GlyphPlaybackCoordinator(policy, nowMillis = { now }, torchDurationMs = duration)
        val events = Channel<GlyphPersistentOutput?>(Channel.UNLIMITED)
        suspend fun run() = coordinator.maintainPersistentOutput({ throw it }) { frames ->
            try { frames.collect { events.send(it) } }
            finally { events.trySend(null) }
        }
        suspend fun output(source: GlyphPersistentSource, intensity: Int, brightness: Int = 3): GlyphPersistentOutput {
            val output = checkNotNull(events.receive())
            check(output.source == source)
            check(output.frame.copyChannels().contentEquals(IntArray(36) { intensity }))
            check(output.brightness == brightness)
            return output
        }
        suspend fun clear() { check(events.receive() == null) }
        suspend fun state(expected: GlyphTorchState) { check(coordinator.torchState.first() == expected) }
    }

    @Test fun toggleUsesFullFrameAndRestoresLatestEssentialRequest(): Unit = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val worker = launch { h.run() }
            try {
                h.coordinator.setPersistentFrame(essential, GlyphFrame.uniform(100)); h.output(essential, 100)
                h.coordinator.toggleTorch(); h.clear()
                val first = h.output(torch, Phone3aGlyphProfile.FRAME_MAX)
                check(first.expiresAtMs == 61_000L)
                check(first.frame.toDriverPayload(3).split(" ").all { it == "93" })
                h.state(GlyphTorchState.ON)
                h.coordinator.setPersistentFrame(essential, GlyphFrame.uniform(200))
                h.coordinator.toggleTorch(); h.clear(); h.output(essential, 200)
                h.state(GlyphTorchState.OFF)
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun brightnessChangeReopensWithoutRenewingDeadline(): Unit = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val worker = launch { h.run() }
            try {
                h.coordinator.toggleTorch(); val first = h.output(torch, 4095)
                h.now += 500; h.policy.value = GlyphRuntimePolicy.Allowed(8)
                h.clear(); val next = h.output(torch, 4095, 8)
                check(first.expiresAtMs == next.expiresAtMs)
                check(next.frame.toDriverPayload(8).split(" ").all { it == "255" })
                h.now = checkNotNull(first.expiresAtMs); h.coordinator.expireTorch(); h.clear()
                h.state(GlyphTorchState.OFF)
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun callReservesOutputAndTorchResumesOnlyBeforeOriginalDeadline(): Unit = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val worker = launch { h.run() }
            try {
                h.coordinator.toggleTorch(); val first = h.output(torch, 4095)
                h.coordinator.withCallPriority {
                    h.coordinator.playCall { h.clear() }
                    h.state(GlyphTorchState.PAUSED)
                    check(h.coordinator.tryPlay { error("call gap") } == null)
                }
                check(h.output(torch, 4095).expiresAtMs == first.expiresAtMs)
                h.coordinator.withCallPriority {
                    h.coordinator.playCall { h.clear() }
                    h.now = checkNotNull(first.expiresAtMs); h.coordinator.expireTorch()
                }
                h.state(GlyphTorchState.OFF)
                check(withTimeoutOrNull(80) { h.events.receiveCatching() } == null)
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun torchPreemptsTransientAndDropsAutomaticEvents(): Unit = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val worker = launch { h.run() }
            val started = CompletableDeferred<Unit>()
            val cleanup = CompletableDeferred<Unit>()
            val releaseCleanup = CompletableDeferred<Unit>()
            val temporary = async {
                h.coordinator.play {
                    try { started.complete(Unit); awaitCancellation() }
                    finally { withContext(NonCancellable) { cleanup.complete(Unit); releaseCleanup.await() } }
                }
            }
            try {
                started.await(); h.coordinator.toggleTorch(); cleanup.await()
                check(h.events.tryReceive().isFailure)
                check(h.coordinator.tryPlay { error("automatic event") } == null)
                check(h.coordinator.play { error("preview") } == GlyphPlaybackResult.Preempted)
                check(h.coordinator.playDiagnostic { error("diagnostic") } == GlyphPlaybackResult.Preempted)
                releaseCleanup.complete(Unit)
                check(temporary.await() == GlyphPlaybackResult.Preempted)
                h.output(torch, 4095)
            } finally { releaseCleanup.complete(Unit); temporary.cancelAndJoin(); worker.cancelAndJoin() }
        }
    }

    @Test fun everyPolicyBlockClearsTorchAndDoesNotRestoreIt(): Unit = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val worker = launch { h.run() }
            try {
                for (block in GlyphRuntimePolicy.Blocked.entries) {
                    h.coordinator.toggleTorch(); h.output(torch, 4095)
                    h.policy.value = block; h.clear(); h.state(GlyphTorchState.BLOCKED)
                    h.coordinator.toggleTorch() // blocked admission
                    h.policy.value = GlyphRuntimePolicy.Allowed(3)
                    h.state(GlyphTorchState.OFF)
                    check(withTimeoutOrNull(50) { h.events.receiveCatching() } == null)
                }
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun musicNeverRestoresAnOldPulseAfterTorch(): Unit = runBlocking {
        withTimeout(5000) {
            val h = Harness(); val worker = launch { h.run() }
            try {
                h.coordinator.setPersistentFrame(music, GlyphFrame.uniform(100)); h.output(music, 100)
                val before = h.coordinator.musicPresentationEpoch
                h.coordinator.toggleTorch(); h.clear(); h.output(torch, 4095)
                check(h.coordinator.musicPresentationEpoch > before)
                check(!h.coordinator.canPresent(music))
                h.coordinator.setPersistentFrame(music, GlyphFrame.uniform(200))
                h.coordinator.toggleTorch(); h.clear()
                check(h.coordinator.canPresent(music))
                check(withTimeoutOrNull(80) { h.events.receiveCatching() } == null)
                h.coordinator.setPersistentFrame(music, GlyphFrame.uniform(300)); h.output(music, 300)
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun timeoutJobClearsRequestWithoutAnyFurtherInput(): Unit = runBlocking {
        withTimeout(5000) {
            val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val coordinator = GlyphPlaybackCoordinator(policy, torchDurationMs = 250L)
            val worker = launch { coordinator.maintainTorchTimeout() }
            try {
                coordinator.toggleTorch()
                check(coordinator.torchState.first() == GlyphTorchState.ON)
                coordinator.torchState.first { it == GlyphTorchState.OFF }
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun transportInvalidationClearsAndNewProcessStartsOff(): Unit = runBlocking {
        val h = Harness()
        h.coordinator.toggleTorch(); h.state(GlyphTorchState.ON)
        h.coordinator.invalidateTransport(); h.state(GlyphTorchState.OFF)
        check(GlyphPlaybackCoordinator(h.policy).torchState.first() == GlyphTorchState.OFF)
    }

    @Test fun exhaustedTransportRetriesClearTorchIntent(): Unit = runBlocking {
        withTimeout(8000) {
            val h = Harness(); var failures = 0
            val worker = launch {
                h.coordinator.maintainPersistentOutput({ failures++ }) { frames ->
                    check(frames.first().source == torch)
                    throw IOException("transport unavailable")
                }
            }
            try {
                h.coordinator.toggleTorch(); h.state(GlyphTorchState.ON)
                h.coordinator.torchState.first { it == GlyphTorchState.OFF }
                check(failures == 4)
            } finally { worker.cancelAndJoin() }
        }
    }
    @Test fun synchronousSnapshotReflectsTapsAndRestrictionsWithoutWaitingForFlow() {
        val h = Harness(duration = 100L)
        check(h.coordinator.currentTorchState() == GlyphTorchState.OFF)
        h.coordinator.toggleTorch()
        check(h.coordinator.currentTorchState() == GlyphTorchState.ON)
        h.coordinator.toggleTorch()
        check(h.coordinator.currentTorchState() == GlyphTorchState.OFF)
        h.coordinator.toggleTorch()
        h.now += 100
        check(h.coordinator.currentTorchState() == GlyphTorchState.OFF)
        h.policy.value = GlyphRuntimePolicy.Blocked.SCHEDULE
        h.coordinator.toggleTorch()
        check(h.coordinator.currentTorchState() == GlyphTorchState.BLOCKED)
    }
}
