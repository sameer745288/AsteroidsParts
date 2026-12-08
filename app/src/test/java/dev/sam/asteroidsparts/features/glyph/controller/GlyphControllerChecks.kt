package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

internal object GlyphControllerChecks {
    fun policy() {
        check(GlyphRuntimePolicy.evaluate(null, false) == GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE)
        for (level in 1..8) for (enabled in listOf(false, true))
            for (saver in listOf(false, true)) for (system in listOf(false, true)) {
                val actual = GlyphRuntimePolicy.evaluate(GlyphSettings(enabled = enabled,
                    brightnessLevel = level, batterySaver = saver), system)
                val expected = when {
                    !enabled -> GlyphRuntimePolicy.Blocked.MASTER_DISABLED
                    saver && system -> GlyphRuntimePolicy.Blocked.POWER_SAVE
                    else -> GlyphRuntimePolicy.Allowed(level)
                }
                check(actual == expected)
            }
    }

    fun blockedAndBrightness() = runBlocking {
        val state = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Blocked.MASTER_DISABLED)
        val controller = GlyphPlaybackCoordinator(state)
        check(controller.play { error("Disabled request opened output") } ==
            GlyphPlaybackResult.Blocked(GlyphRuntimePolicy.Blocked.MASTER_DISABLED))
        for (level in 1..8) {
            state.value = GlyphRuntimePolicy.Allowed(level)
            check(controller.play { check(it == level) } == GlyphPlaybackResult.Completed)
        }
    }

    fun policyChangesStopPlayback() = runBlocking {
        withTimeout(5_000) {
            val state = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val coordinator = GlyphPlaybackCoordinator(state)
            for (next in listOf(GlyphRuntimePolicy.Blocked.MASTER_DISABLED,
                GlyphRuntimePolicy.Blocked.POWER_SAVE, GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE,
                GlyphRuntimePolicy.Allowed(8))) {
                state.value = GlyphRuntimePolicy.Allowed(3)
                val started = CompletableDeferred<Unit>()
                var cleared = false
                val result = async {
                    coordinator.play {
                        try { started.complete(Unit); awaitCancellation() }
                        finally { cleared = true }
                    }
                }
                started.await()
                state.value = next
                check(result.await() == GlyphPlaybackResult.PolicyChanged)
                check(cleared)
            }
        }
    }

    fun queuedRequestsRecheckPolicy() = runBlocking {
        withTimeout(5_000) {
            val state = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val coordinator = GlyphPlaybackCoordinator(state)
            val started = CompletableDeferred<Unit>()
            val cleanupStarted = CompletableDeferred<Unit>()
            val allowCleanup = CompletableDeferred<Unit>()
            val first = async {
                coordinator.play {
                    try { started.complete(Unit); awaitCancellation() }
                    finally { withContext(NonCancellable) { cleanupStarted.complete(Unit); allowCleanup.await() } }
                }
            }
            started.await()
            val second = async { coordinator.play { error("Blocked queued request ran") } }
            yield()
            state.value = GlyphRuntimePolicy.Blocked.POWER_SAVE
            cleanupStarted.await()
            check(!second.isCompleted)
            allowCleanup.complete(Unit)
            check(first.await() == GlyphPlaybackResult.PolicyChanged)
            check(second.await() == GlyphPlaybackResult.Blocked(GlyphRuntimePolicy.Blocked.POWER_SAVE))
        }
    }

    fun cancellationAndFailureReleaseOwner() = runBlocking {
        withTimeout(5_000) {
            val state = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val controller = GlyphPlaybackCoordinator(state)
            val started = CompletableDeferred<Unit>()
            var cleared = false
            val job = launch {
                controller.play {
                    try { started.complete(Unit); awaitCancellation() }
                    finally { cleared = true }
                }
            }
            started.await()
            job.cancelAndJoin()
            check(cleared)
            val failure = IllegalStateException("test hardware failure")
            check(runCatching { controller.play { throw failure } }.exceptionOrNull() === failure)
            check(controller.play {} == GlyphPlaybackResult.Completed)
        }
    }
}
