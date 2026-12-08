package dev.sam.asteroidsparts.features.glyph.controller

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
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
}

/** One output owner. Policy is checked after acquiring ownership, not while queuing.
 * Any effective policy change stops the old request; cleanup finishes before the next owner.
 * Caller cancellation also cancels playback (e.g. a preview Activity leaving the foreground).
 */
internal class GlyphPlaybackCoordinator(
    private val policy: StateFlow<GlyphRuntimePolicy>,
    private val outputLock: Mutex = Mutex(),
) {
    suspend fun play(action: suspend (brightnessLevel: Int) -> Unit): GlyphPlaybackResult =
        outputLock.withLock { playOwned(action) }

    /** Automatic events must not queue behind an unrelated preview. */
    suspend fun tryPlay(action: suspend (Int) -> Unit): GlyphPlaybackResult? {
        if (!outputLock.tryLock()) return null
        return try { playOwned(action) } finally { outputLock.unlock() }
    }

    private suspend fun playOwned(action: suspend (Int) -> Unit): GlyphPlaybackResult {
        val initial = policy.value
        if (initial is GlyphRuntimePolicy.Blocked) return GlyphPlaybackResult.Blocked(initial)
        initial as GlyphRuntimePolicy.Allowed
        return coroutineScope {
            val change = async { policy.first { it != initial } }
            val playback = async { action(initial.brightnessLevel) }
            try {
                select<GlyphPlaybackResult> {
                    change.onAwait { GlyphPlaybackResult.PolicyChanged }
                    playback.onAwait { GlyphPlaybackResult.Completed }
                }
            } finally {
                // Hold the shared output lock through engine cleanup and transport unbind.
                withContext(NonCancellable) {
                    playback.cancelAndJoin()
                    change.cancelAndJoin()
                }
            }
        }
    }
}
