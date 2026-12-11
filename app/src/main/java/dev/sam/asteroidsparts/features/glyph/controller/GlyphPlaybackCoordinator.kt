package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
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
    // Admission is separate from actual hardware ownership. Persistent output can be
    // suspended by an admitted event, but it never makes tryPlay report "busy".
    private val transientLock = Mutex()
    private val transientActive = MutableStateFlow(false)
    private val persistentFrames = MutableStateFlow<Map<GlyphPersistentSource, GlyphFrame>>(emptyMap())

    fun setPersistentFrame(source: GlyphPersistentSource, frame: GlyphFrame?) {
        while (true) {
            val current = persistentFrames.value
            val previous = current[source]
            val desired = frame?.takeUnless { it.copyChannels().all { value -> value == 0 } }
            if (previous == null && desired == null) return
            if (previous != null && desired != null &&
                previous.copyChannels().contentEquals(desired.copyChannels())) return
            val next = if (desired == null) current - source else current + (source to desired)
            if (persistentFrames.compareAndSet(current, next)) return
        }
    }

    private data class PersistentSession(val source: GlyphPersistentSource, val brightness: Int)

    private fun desiredOutput(
        frames: Map<GlyphPersistentSource, GlyphFrame>, runtime: GlyphRuntimePolicy,
        call: Boolean, transient: Boolean,
    ): GlyphPersistentOutput? {
        if (call || transient || runtime !is GlyphRuntimePolicy.Allowed) return null
        val source = GlyphPersistentSource.entries.firstOrNull { it in frames } ?: return null
        return GlyphPersistentOutput(source, checkNotNull(frames[source]), runtime.brightnessLevel)
    }

    private fun GlyphPersistentOutput.session() = PersistentSession(source, brightness)

    /** One live session per source and brightness. Frame changes are delivered in-place;
     * cancellation, policy changes and preemption still clear before releasing ownership.
     */
    suspend fun maintainPersistentOutput(
        onFailure: (Exception) -> Unit,
        hold: suspend (Flow<GlyphPersistentOutput>) -> Unit,
    ) {
        val targets = combine(persistentFrames, policy, callPending, transientActive, ::desiredOutput)
            .distinctUntilChanged()
        targets.map { it?.session() }.distinctUntilChanged().collectLatest { session ->
            if (session == null) return@collectLatest
            for (attempt in 0..PERSISTENT_RETRY_DELAYS.size) {
                val failed = outputLock.withLock {
                    if (session != desiredOutput(persistentFrames.value, policy.value,
                            callPending.value, transientActive.value)?.session()) return@withLock false
                    try {
                        // Cold flow: start from the latest request after acquiring the lock.
                        // The outer collector cancels the session if the owner changes.
                        hold(targets.filterNotNull().filter { it.session() == session })
                        false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        onFailure(e)
                        true
                    }
                }
                if (!failed || attempt == PERSISTENT_RETRY_DELAYS.size) break
                delay(PERSISTENT_RETRY_DELAYS[attempt])
            }
        }
    }

    private companion object {
        val PERSISTENT_RETRY_DELAYS = longArrayOf(250L, 1_000L, 3_000L)
    }

    private suspend fun <T> admitted(action: suspend () -> T): T {
        transientActive.value = true
        return try { outputLock.withLock { action() } }
        finally { transientActive.value = false }
    }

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
        return transientLock.withLock {
            if (callPending.value) GlyphPlaybackResult.Preempted
            else admitted { playOwned(action) }
        }
    }

    /** Automatic events must not queue behind an unrelated preview. */
    suspend fun tryPlay(action: suspend (Int) -> Unit): GlyphPlaybackResult? {
        if (callPending.value || !transientLock.tryLock()) return null
        return try {
            if (callPending.value) null else admitted { playOwned(action) }
        } finally { transientLock.unlock() }
    }

    /** Raw diagnostics bypass the saved policy, but not call preemption or ownership. */
    suspend fun playDiagnostic(action: suspend () -> Unit): GlyphPlaybackResult {
        if (callPending.value) return GlyphPlaybackResult.Preempted
        return transientLock.withLock {
            if (callPending.value) GlyphPlaybackResult.Preempted
            else admitted { playOwned({ action() }, diagnostic = true) }
        }
    }

    private suspend fun playOwned(action: suspend (Int) -> Unit, isCall: Boolean = false, diagnostic: Boolean = false): GlyphPlaybackResult {
        if (!isCall && callPending.value) return GlyphPlaybackResult.Preempted
        val initial = if (diagnostic) null else policy.value
        if (initial is GlyphRuntimePolicy.Blocked) return GlyphPlaybackResult.Blocked(initial)
        val level = (initial as? GlyphRuntimePolicy.Allowed)?.brightnessLevel ?: 1
        return coroutineScope {
            val change = if (initial == null) null else async { policy.first { it != initial } }
            val preemption = if (isCall) null else async { callPending.first { it } }
            val playback = async { action(level) }
            try {
                select<GlyphPlaybackResult> {
                    change?.let { it.onAwait { GlyphPlaybackResult.PolicyChanged } }
                    preemption?.let { it.onAwait { GlyphPlaybackResult.Preempted } }
                    playback.onAwait { GlyphPlaybackResult.Completed }
                }
            } finally {
                // Hold the shared output lock through engine cleanup and transport unbind.
                withContext(NonCancellable) {
                    playback.cancelAndJoin()
                    change?.cancelAndJoin()
                    preemption?.cancelAndJoin()
                }
            }
        }
    }
}

/** Ordered priority for persistent sources; temporary playback always wins. */
internal enum class GlyphPersistentSource {
    ESSENTIAL_NOTIFICATIONS, NOTIFICATION_PROGRESS, MEDIA_PROGRESS, DIAGNOSTIC
}

internal data class GlyphPersistentOutput(
    val source: GlyphPersistentSource,
    val frame: GlyphFrame,
    val brightness: Int,
)
