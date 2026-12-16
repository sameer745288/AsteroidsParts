package dev.sam.asteroidsparts.features.glyph.engine

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class ForegroundPreviewOwnerTest {
    @Test fun replacementWaitsForCancelledTransportCleanup() = runBlocking {
        withTimeout(5_000) {
            val owner = ForegroundPreviewOwner()
            val clearing = CompletableDeferred<Unit>()
            val cleaned = CompletableDeferred<Unit>()
            val old = PreviewAttempt()
            val first = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(old) {
                    try { awaitCancellation() } finally {
                        withContext(NonCancellable) { clearing.complete(Unit); cleaned.await() }
                    }
                }
            }
            val started = CompletableDeferred<Unit>()
            val next = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(PreviewAttempt()) { started.complete(Unit) }
            }
            try {
                clearing.await()
                check(!started.isCompleted)
            } finally { cleaned.complete(Unit) }
            started.await(); first.join(); next.join()
        }
        Unit
    }

    @Test fun latestRequestSkipsIntermediateQueuedPreview() = runBlocking {
        withTimeout(5_000) {
            val owner = ForegroundPreviewOwner()
            val gate = CompletableDeferred<Unit>()
            val clearing = CompletableDeferred<Unit>()
            val first = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(PreviewAttempt()) {
                    try { awaitCancellation() } finally {
                        withContext(NonCancellable) { clearing.complete(Unit); gate.await() }
                    }
                }
            }
            var secondPlayed = false
            val second = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(PreviewAttempt()) { secondPlayed = true }
            }
            val thirdPlayed = CompletableDeferred<Unit>()
            val third = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(PreviewAttempt()) { thirdPlayed.complete(Unit) }
            }
            try { clearing.await(); check(!thirdPlayed.isCompleted) } finally { gate.complete(Unit) }
            thirdPlayed.await(); first.join(); second.join(); third.join()
            check(!secondPlayed)
        }
        Unit
    }

    @Test fun disposedAttemptCannotStartOrPublishOrCompleteReplacement() = runBlocking {
        val owner = ForegroundPreviewOwner()
        val stale = PreviewAttempt()
        stale.dispose()
        var writes = 0
        owner.play(stale) { writes++ }
        stale.publish { writes++ }
        stale.finish { writes++ }
        check(writes == 0)
        val next = PreviewAttempt()
        owner.play(next) { next.publish { writes++ } }
        next.finish { writes++ }
        stale.finish { writes++ }
        check(writes == 2)
    }

    @Test fun lateFrameAfterPreemptionCannotEscapeItsAttempt() = runBlocking {
        withTimeout(5_000) {
            val owner = ForegroundPreviewOwner()
            val old = PreviewAttempt()
            val received = mutableListOf<String>()
            val first = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    owner.play(old) {
                        old.publish { received += "old" }
                        try { awaitCancellation() } finally { old.publish { received += "stale" } }
                    }
                } finally { old.finish { received += "old-finished" } }
            }
            val new = PreviewAttempt()
            val next = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(new) { new.publish { received += "new" } }
            }
            first.join(); next.join()
            check("stale" !in received)
            check(received.count { it == "old-finished" } == 1)
            check(received.count { it == "new" } == 1)
        }
        Unit
    }

    @Test fun cancellationWhileQueuedDoesNotRestartEarlierPreview() = runBlocking {
        withTimeout(5_000) {
            val owner = ForegroundPreviewOwner()
            val gate = CompletableDeferred<Unit>()
            val first = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(PreviewAttempt()) {
                    try { awaitCancellation() } finally { withContext(NonCancellable) { gate.await() } }
                }
            }
            val next = PreviewAttempt()
            var played = false
            val queued = launch(start = CoroutineStart.UNDISPATCHED) { owner.play(next) { played = true } }
            next.dispose()
            gate.complete(Unit)
            first.join(); queued.join()
            check(!played)
            owner.play(PreviewAttempt()) { played = true }
            check(played)
        }
        Unit
    }

    @Test fun finishCallbackIsOneShotAndLatePublishIsIgnored() {
        val attempt = PreviewAttempt()
        val job = Job()
        check(attempt.attach(job))
        var result = 0
        attempt.publish { result++ }
        attempt.finish { result++ }
        attempt.publish { result++ }
        attempt.finish { result++ }
        attempt.dispose()
        check(result == 2 && job.isCancelled)
    }

    @Test fun callCancelsPreparingPreviewBeforeItCanPublish() = runBlocking {
        withTimeout(5_000) {
            val owner = ForegroundPreviewOwner()
            val calls = MutableStateFlow(false)
            val attempt = PreviewAttempt()
            val preparing = CompletableDeferred<Unit>()
            var frames = 0
            val job = launch {
                owner.play(attempt, calls) {
                    preparing.complete(Unit)
                    try { awaitCancellation() } finally { attempt.publish { frames++ } }
                }
            }
            preparing.await()
            calls.value = true
            job.join()
            check(job.isCancelled && frames == 0)
            calls.value = false
            owner.play(PreviewAttempt(), calls) { frames++ }
            check(frames == 1)
        }
        Unit
    }

    @Test fun callCancelsQueuedPreviewEvenIfCallEndsBeforeOldCleanup() = runBlocking {
        withTimeout(5_000) {
            val owner = ForegroundPreviewOwner()
            val calls = MutableStateFlow(false)
            val gate = CompletableDeferred<Unit>()
            val first = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(PreviewAttempt()) {
                    try { awaitCancellation() } finally { withContext(NonCancellable) { gate.await() } }
                }
            }
            var played = false
            val queued = launch(start = CoroutineStart.UNDISPATCHED) {
                owner.play(PreviewAttempt(), calls) { played = true }
            }
            try {
                calls.value = true
                queued.join()
                calls.value = false
            } finally { gate.complete(Unit) }
            first.join()
            check(queued.isCancelled && !played)
        }
        Unit
    }

}
