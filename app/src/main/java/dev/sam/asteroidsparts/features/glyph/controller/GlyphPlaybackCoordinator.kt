package dev.sam.asteroidsparts.features.glyph.controller

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal sealed interface GlyphPlaybackResult {
    data object Completed : GlyphPlaybackResult
    data class Blocked(val reason: GlyphRuntimePolicy.Blocked) : GlyphPlaybackResult
    data object PolicyChanged : GlyphPlaybackResult
    data object Preempted : GlyphPlaybackResult
}

/** One output owner. Policy is checked after acquiring ownership, not while queuing.
 * Any effective policy change stops the old request; cleanup finishes before the next owner.
 * Caller cancellation also cancels playback (e.g. a preview Activity leaving the foreground).
 */
internal class GlyphPlaybackCoordinator(
    private val policy: StateFlow<GlyphRuntimePolicy>,
    private val outputLock: Mutex = Mutex(),
) {
    private val callReservation = Mutex()
    private val callPending = MutableStateFlow(false)

    /** Reserve across the complete ringing session, including gaps between animation cycles. */
    suspend fun <T> withCallPriority(action: suspend () -> T): T = callReservation.withLock {
        callPending.value = true
        try { action() } finally { callPending.value = false }
    }

    /** Only the call reservation owner may use this path. */
    suspend fun playCall(action: suspend (Int) -> Unit): GlyphPlaybackResult =
        outputLock.withLock { check(callPending.value); playOwned(action, isCall = true) }

    suspend fun play(action: suspend (brightnessLevel: Int) -> Unit): GlyphPlaybackResult {
        if (callPending.value) return GlyphPlaybackResult.Preempted
        return outputLock.withLock { playOwned(action) }
    }

    /** Automatic events must not queue behind an unrelated preview. */
    suspend fun tryPlay(action: suspend (Int) -> Unit): GlyphPlaybackResult? {
        if (callPending.value || !outputLock.tryLock()) return null
        return try { playOwned(action) } finally { outputLock.unlock() }
    }

    private suspend fun playOwned(action: suspend (Int) -> Unit, isCall: Boolean = false): GlyphPlaybackResult {
        if (!isCall && callPending.value) return GlyphPlaybackResult.Preempted
        val initial = policy.value
        if (initial is GlyphRuntimePolicy.Blocked) return GlyphPlaybackResult.Blocked(initial)
        initial as GlyphRuntimePolicy.Allowed
        return coroutineScope {
            val change = async { policy.first { it != initial } }
            val preemption = if (isCall) null else async { callPending.first { it } }
            val playback = async { action(initial.brightnessLevel) }
            try {
                select<GlyphPlaybackResult> {
                    change.onAwait { GlyphPlaybackResult.PolicyChanged }
                    preemption?.let { it.onAwait { GlyphPlaybackResult.Preempted } }
                    playback.onAwait { GlyphPlaybackResult.Completed }
                }
            } finally {
                // Hold the shared output lock through engine cleanup and transport unbind.
                withContext(NonCancellable) {
                    playback.cancelAndJoin()
                    change.cancelAndJoin()
                    preemption?.cancelAndJoin()
                }
            }
        }
    }
}
