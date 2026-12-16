package dev.sam.asteroidsparts.features.glyph.engine

import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One ephemeral attempt per immutable UI request. The UI may dispose this
 * attempt while the old transport is still unwinding on an IO dispatcher. */
internal class PreviewAttempt {
    private var closed = false
    private var job: Job? = null

    @Synchronized fun attach(playback: Job): Boolean {
        if (closed) return false
        check(job == null) { "Preview attempt reused" }
        job = playback
        return true
    }

    @Synchronized fun publish(action: () -> Unit) {
        if (!closed && job?.isActive == true) action()
    }

    /** Preemption stops playback but lets its own UI settle when it completes. */
    fun cancelPlayback() {
        val playback = synchronized(this) { job }
        playback?.cancel()
    }

    /** Finish at most once. A disposed attempt cannot change a replacement UI. */
    @Synchronized fun finish(action: () -> Unit) {
        if (closed) return
        closed = true
        action()
    }

    fun dispose() {
        finish {}
        cancelPlayback()
    }
}

/** Latest explicit foreground preview wins. Serialize through cleanup even for
 * visual-only playback, independently of the physical controller's priorities.
 * This owner holds no saved settings, frames, Activity or audio files. */
internal class ForegroundPreviewOwner {
    private val ownership = Mutex()
    private var latest: PreviewAttempt? = null

    suspend fun play(attempt: PreviewAttempt, interruptions: Flow<Boolean>? = null,
        block: suspend () -> Unit) = coroutineScope {
        val job = checkNotNull(coroutineContext[Job])
        if (!attempt.attach(job)) return@coroutineScope
        // Observe interruptions before waiting for the previous preview's cleanup.
        val watcher = interruptions?.let { events -> launch(start = CoroutineStart.UNDISPATCHED) {
            events.first { it }
            job.cancel()
        } }
        try {
            coroutineContext.ensureActive()
            val previous = synchronized(this@ForegroundPreviewOwner) {
                val old = latest
                latest = attempt
                old
            }
            previous?.cancelPlayback()
            ownership.withLock {
                coroutineContext.ensureActive()
                if (synchronized(this@ForegroundPreviewOwner) { latest === attempt }) block()
            }
        } finally {
            watcher?.cancel()
            synchronized(this@ForegroundPreviewOwner) {
                if (latest === attempt) latest = null
            }
        }
    }
}
