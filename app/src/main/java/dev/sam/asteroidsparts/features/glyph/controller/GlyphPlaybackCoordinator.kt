package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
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
import kotlinx.coroutines.flow.onEach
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
    private val checkDeadline: () -> Unit = {},
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val torchDurationMs: Long = 60_000L,
) {
    private val transportEpoch = MutableStateFlow(0L)

    /** Main-thread readiness edge. Recreate the session and its duplicate cache, including
     * after the last retry. An epoch never renews a transient or a volume deadline.
     */
    fun invalidateTransport() {
        setPersistentFrame(GlyphPersistentSource.GLYPH_TORCH, null)
        discardMusicFrame("transport_invalidated")
        transportEpoch.value++
    }

    private val callReservation = Mutex()
    private val callPending = MutableStateFlow(false)
    val callReserved: StateFlow<Boolean> = callPending
    // Admission is separate from actual hardware ownership. Persistent output can be
    // suspended by an admitted event, but it never makes tryPlay report "busy".
    private val transientLock = Mutex()
    private val transientActive = MutableStateFlow(false)
    private val previewAudioActive = MutableStateFlow(false)
    private val previewAudioLock = Mutex()
    private val previewMusicLock = Any()
    @Volatile private var musicReleaseReason = "released"
    fun musicCloseReason(brightness: Long = 0): String = when {
        policy.value !is GlyphRuntimePolicy.Allowed -> "policy_blocked"
        brightness > 0 && (policy.value as? GlyphRuntimePolicy.Allowed)?.brightnessLevel?.toLong() != brightness -> "brightness_changed"
        callPending.value -> "call_preemption"
        transientActive.value -> "temporary_animation"
        previewAudioActive.value -> "preview_audio"
        persistentFrames.value.keys.any { it.ordinal < GlyphPersistentSource.MUSIC_VISUALIZATION.ordinal } -> "higher_persistent"
        else -> musicReleaseReason
    }

    private val musicEpoch = MutableStateFlow(0L)
    val musicPresentationEpoch: Long get() = musicEpoch.value
    @Volatile private var failedMusic: Request? = null
    private class Request(val frame: GlyphFrame, val expiresAtMs: Long?) {
        fun eligible(nowMs: Long) = expiresAtMs == null || nowMs < expiresAtMs
    }
    private val persistentFrames = MutableStateFlow<Map<GlyphPersistentSource, Request>>(emptyMap())

    private val torch = GlyphPersistentSource.GLYPH_TORCH

    private fun torchRequested(): Boolean = persistentFrames.value[torch]?.eligible(nowMillis()) == true
    private fun reservedForHigherPriority(): Boolean = callPending.value || torchRequested()

    private fun torchPresentation(requested: Boolean, runtime: GlyphRuntimePolicy, call: Boolean, transient: Boolean): GlyphTorchState = when {
        runtime !is GlyphRuntimePolicy.Allowed -> GlyphTorchState.BLOCKED
        !requested -> GlyphTorchState.OFF
        call || transient -> GlyphTorchState.PAUSED
        else -> GlyphTorchState.ON
    }

    fun currentTorchState(): GlyphTorchState = torchPresentation(torchRequested(), policy.value, callPending.value, transientActive.value)

    val torchState: Flow<GlyphTorchState> = combine(persistentFrames, policy, callPending, transientActive) { frames, runtime, call, transient ->
        torchPresentation(frames[torch]?.eligible(nowMillis()) == true, runtime, call, transient)
    }.distinctUntilChanged()

    /** Manual intent is process-local, never persisted or automatically restored after a block. */
    fun toggleTorch() {
        checkDeadline()
        expireTorch()
        if (torchRequested()) setPersistentFrame(torch, null)
        else if (policy.value is GlyphRuntimePolicy.Allowed) {
            setPersistentFrame(torch, GlyphFrame.uniform(Phone3aGlyphProfile.FRAME_MAX),
                expiresAtMs = nowMillis() + torchDurationMs)
        }
    }

    private fun removeTorch(request: Request) {
        while (true) {
            val current = persistentFrames.value
            if (current[torch] !== request || persistentFrames.compareAndSet(current, current - torch)) return
        }
    }

    fun expireTorch() {
        persistentFrames.value[torch]?.let { if (!it.eligible(nowMillis())) removeTorch(it) }
    }

    fun clearTorch() = setPersistentFrame(torch, null)

    /** One cancellable deadline per activation; no periodic frame or timer polling. */
    suspend fun maintainTorchTimeout() {
        persistentFrames.map { it[torch] }.distinctUntilChanged().collectLatest { request ->
            if (request != null) {
                while (request.eligible(nowMillis())) {
                    delay((checkNotNull(request.expiresAtMs) - nowMillis()).coerceAtLeast(1L))
                }
                removeTorch(request)
            }
        }
    }

    /** Availability ignores this source's own request, so an absent music frame can resume. */
    fun canPresent(source: GlyphPersistentSource): Boolean =
        policy.value is GlyphRuntimePolicy.Allowed && !callPending.value && !transientActive.value &&
            !(source == GlyphPersistentSource.MUSIC_VISUALIZATION && previewAudioActive.value) &&
            persistentFrames.value.none { (key, request) -> key.ordinal < source.ordinal && request.eligible(nowMillis()) }

    fun presentationState(source: GlyphPersistentSource): Flow<GlyphPresentationState> =
        combine(persistentFrames, policy, callPending,
            combine(transientActive, previewAudioActive) { transient, audio ->
                transient || (audio && source == GlyphPersistentSource.MUSIC_VISUALIZATION)
            }, musicEpoch) { frames, runtime, call, transient, epoch ->
            GlyphPresentationState(runtime is GlyphRuntimePolicy.Allowed && !call && !transient &&
                frames.none { (key, request) -> key.ordinal < source.ordinal && request.eligible(nowMillis()) }, epoch)
        }.distinctUntilChanged()

    /** Preview audio belongs to its own animation, not the global music mix.
     * Even a screen-only preview must not create physical music output if policy
     * changes mid-playback. No hardware lease or other priority is acquired here. */
    suspend fun <T> withPreviewAudio(action: suspend () -> T): T = previewAudioLock.withLock {
        synchronized(previewMusicLock) {
            previewAudioActive.value = true
            discardMusicFrame("preview_audio")
        }
        try { action() } finally {
            synchronized(previewMusicLock) {
                discardMusicFrame("preview_audio_ended")
                previewAudioActive.value = false
            }
        }
    }

    private fun discardMusicFrame(reason: String) {
        musicReleaseReason = reason
        musicEpoch.value++ // Remembers even a preemption too brief for StateFlow collectors.
        while (true) {
            val current = persistentFrames.value
            if (GlyphPersistentSource.MUSIC_VISUALIZATION !in current ||
                persistentFrames.compareAndSet(current, current - GlyphPersistentSource.MUSIC_VISUALIZATION)) return
        }
    }

    fun setPersistentFrame(source: GlyphPersistentSource, frame: GlyphFrame?, keepOff: Boolean = false,
        releaseReason: String = "released", expiresAtMs: Long? = null) {
        if (frame != null) {
            checkDeadline()
            if ((source == GlyphPersistentSource.VOLUME_INDICATOR || source == torch) &&
                policy.value !is GlyphRuntimePolicy.Allowed) return
        }
        require(!keepOff || source == GlyphPersistentSource.MUSIC_VISUALIZATION)
        require(expiresAtMs == null || source == GlyphPersistentSource.VOLUME_INDICATOR || source == torch)
        require(source != torch || frame == null || expiresAtMs != null)
        // Serialize music publication with preview suppression edges, after policy
        // refresh (which may call back into this controller) has completed.
        if (source == GlyphPersistentSource.MUSIC_VISUALIZATION) synchronized(previewMusicLock) {
            updatePersistentFrame(source, frame, keepOff, releaseReason, expiresAtMs)
        } else updatePersistentFrame(source, frame, keepOff, releaseReason, expiresAtMs)
    }

    private fun updatePersistentFrame(source: GlyphPersistentSource, frame: GlyphFrame?, keepOff: Boolean,
        releaseReason: String, expiresAtMs: Long?) {
        if (source == GlyphPersistentSource.MUSIC_VISUALIZATION && frame == null &&
            GlyphPersistentSource.MUSIC_VISUALIZATION in persistentFrames.value) musicReleaseReason = releaseReason
        // Never retain hidden music pulses for restoration. The monitor must publish fresh input.
        while (true) {
            if (source == GlyphPersistentSource.MUSIC_VISUALIZATION && frame != null && !canPresent(source)) return
            val current = persistentFrames.value
            val previous = current[source]
            val desired = frame?.takeUnless { it.isOff() && !keepOff ||
                expiresAtMs?.let { deadline -> nowMillis() >= deadline } == true }?.let { Request(it, expiresAtMs) }
            if (previous == null && desired == null) return
            if (previous != null && desired != null &&
                previous !== failedMusic && previous.expiresAtMs == desired.expiresAtMs && previous.frame.sameChannels(desired.frame)) return
            val next = if (desired == null) current - source else current + (source to desired)
            val withoutStaleMusic = if (desired != null && source.ordinal < GlyphPersistentSource.MUSIC_VISUALIZATION.ordinal)
                next - GlyphPersistentSource.MUSIC_VISUALIZATION else next
            if (persistentFrames.compareAndSet(current, withoutStaleMusic)) {
                if (desired != null && previous == null && source.ordinal < GlyphPersistentSource.MUSIC_VISUALIZATION.ordinal) {
                    musicReleaseReason = "higher_persistent"
                    musicEpoch.value++
                }
                return
            }
        }
    }

    private data class PersistentSession(val source: GlyphPersistentSource, val brightness: Int, val torchDeadline: Long?)

    private fun desiredOutput(
        frames: Map<GlyphPersistentSource, Request>, runtime: GlyphRuntimePolicy,
        call: Boolean, transient: Boolean, previewAudio: Boolean,
    ): GlyphPersistentOutput? {
        if (call || transient || runtime !is GlyphRuntimePolicy.Allowed) return null
        val now = nowMillis()
        val source = GlyphPersistentSource.entries.firstOrNull {
            frames[it]?.eligible(now) == true && !(previewAudio && it == GlyphPersistentSource.MUSIC_VISUALIZATION)
        } ?: return null
        val request = checkNotNull(frames[source])
        return GlyphPersistentOutput(source, request.frame, runtime.brightnessLevel, request.expiresAtMs)
    }

    private fun GlyphPersistentOutput.session() = PersistentSession(source, brightness, expiresAtMs.takeIf { source == torch })

    /** One live session per source and brightness. Frame changes are delivered in-place;
     * cancellation, policy changes and preemption still clear before releasing ownership.
     */
    suspend fun maintainPersistentOutput(
        onFailure: (Exception) -> Unit,
        hold: suspend (Flow<GlyphPersistentOutput>) -> Unit,
    ) {
        // Drop perishable frames before waiting for cancellation and hardware cleanup.
        // The policy can reopen while a slow Binder clear is still in flight.
        val observed = policy.onEach { runtime ->
            if (runtime is GlyphRuntimePolicy.Blocked) {
                if (GlyphPersistentSource.MUSIC_VISUALIZATION in persistentFrames.value) discardMusicFrame("policy_blocked")
                setPersistentFrame(GlyphPersistentSource.VOLUME_INDICATOR, null)
                clearTorch()
            }
        }
        val activity = combine(transientActive, previewAudioActive) { transient, audio -> transient to audio }
        val targets = combine(persistentFrames, observed, callPending, activity, transportEpoch) {
                frames, runtime, call, active, epoch ->
            desiredOutput(frames, runtime, call, active.first, active.second) to epoch
        }
        targets.map { (output, epoch) -> output?.session() to epoch }
            .distinctUntilChanged().collectLatest { (session, epoch) ->
            if (session == null) return@collectLatest
            if (session.source == GlyphPersistentSource.MUSIC_VISUALIZATION) failedMusic = null
            for (attempt in 0..PERSISTENT_RETRY_DELAYS.size) {
                // After loss, a failed music sample must never be the first frame of a new
                // session. Wait without holding the output lock for another publication.
                val stale = if (session.source == GlyphPersistentSource.MUSIC_VISUALIZATION) failedMusic else null
                if (stale != null) persistentFrames.first { it[session.source] !== stale }
                val failed = outputLock.withLock {
                    checkDeadline()
                    if (epoch != transportEpoch.value || session != desiredOutput(persistentFrames.value, policy.value,
                            callPending.value, transientActive.value, previewAudioActive.value)?.session()) return@withLock false
                    try {
                        // Cold flow: start from the latest request after acquiring the lock.
                        // The outer collector cancels the session if the owner changes.
                        hold(targets.filter { it.second == epoch }.map { it.first }
                            .filterNotNull().filter { it.session() == session }.distinctUntilChanged())
                        false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (session.source == GlyphPersistentSource.MUSIC_VISUALIZATION) {
                            failedMusic = persistentFrames.value[session.source]
                        }
                        onFailure(e)
                        true
                    }
                }
                if (failed && attempt == PERSISTENT_RETRY_DELAYS.size && session.source == torch) {
                    // A failure from an earlier session must not clear a newer activation.
                    persistentFrames.value[torch]?.takeIf { it.expiresAtMs == session.torchDeadline }?.let(::removeTorch)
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
        discardMusicFrame("temporary_animation")
        return try { outputLock.withLock { action() } }
        finally { transientActive.value = false }
    }

    /** Reserve across the complete ringing session, including gaps between animation cycles. */
    suspend fun <T> withCallPriority(action: suspend () -> T): T = callReservation.withLock {
        callPending.value = true
        discardMusicFrame("call_preemption")
        try { action() } finally { callPending.value = false }
    }

    /** Only the call reservation owner may use this path. */
    suspend fun playCall(action: suspend (Int) -> Unit): GlyphPlaybackResult =
        outputLock.withLock { check(callPending.value); playOwned(action, isCall = true) }

    suspend fun play(action: suspend (brightnessLevel: Int) -> Unit): GlyphPlaybackResult {
        if (reservedForHigherPriority()) return GlyphPlaybackResult.Preempted
        return transientLock.withLock {
            if (reservedForHigherPriority()) GlyphPlaybackResult.Preempted
            else admitted { playOwned(action) }
        }
    }

    /** Automatic events must not queue behind an unrelated preview. */
    suspend fun tryPlay(action: suspend (Int) -> Unit): GlyphPlaybackResult? {
        if (reservedForHigherPriority() || !transientLock.tryLock()) return null
        return try {
            if (reservedForHigherPriority()) null else admitted { playOwned(action) }
        } finally { transientLock.unlock() }
    }

    /** Raw diagnostics bypass the saved policy, but not call preemption or ownership. */
    suspend fun playDiagnostic(action: suspend () -> Unit): GlyphPlaybackResult {
        if (reservedForHigherPriority()) return GlyphPlaybackResult.Preempted
        return transientLock.withLock {
            if (reservedForHigherPriority()) GlyphPlaybackResult.Preempted
            else admitted { playOwned({ action() }, diagnostic = true) }
        }
    }

    private suspend fun playOwned(action: suspend (Int) -> Unit, isCall: Boolean = false, diagnostic: Boolean = false): GlyphPlaybackResult {
        if (!isCall && reservedForHigherPriority()) return GlyphPlaybackResult.Preempted
        if (!diagnostic || !LEGACY_DIAGNOSTICS) checkDeadline()
        val initial = if (diagnostic && LEGACY_DIAGNOSTICS) null else policy.value
        if (initial is GlyphRuntimePolicy.Blocked) return GlyphPlaybackResult.Blocked(initial)
        val level = (initial as? GlyphRuntimePolicy.Allowed)?.brightnessLevel ?: 1
        return coroutineScope {
            val change = if (initial == null) null else async { policy.first { it != initial } }
            val preemption = if (isCall) null else async {
                combine(callPending, persistentFrames) { call, frames ->
                    call || frames[torch]?.eligible(nowMillis()) == true
                }.first { it }
            }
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

/** Ordered persistent priority. Calls and admitted transients share the same output mutex. */
internal enum class GlyphPersistentSource {
    GLYPH_TORCH, ESSENTIAL_NOTIFICATIONS, VOLUME_INDICATOR, NOTIFICATION_PROGRESS, MEDIA_PROGRESS, MUSIC_VISUALIZATION, DIAGNOSTIC
}

internal data class GlyphPersistentOutput(
    val source: GlyphPersistentSource,
    val frame: GlyphFrame,
    val brightness: Int,
    val expiresAtMs: Long? = null,
)

/** Epoch survives conflated short preemptions so music cannot restore an old envelope. */
internal data class GlyphPresentationState(val available: Boolean, val epoch: Long)

/** ON is requested output, not a physical LED acknowledgement. PAUSED retains intent for calls. */
internal enum class GlyphTorchState(val requested: Boolean) {
    BLOCKED(false), OFF(false), ON(true), PAUSED(true)
}
