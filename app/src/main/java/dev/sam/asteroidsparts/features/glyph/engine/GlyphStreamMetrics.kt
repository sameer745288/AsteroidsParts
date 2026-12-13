package dev.sam.asteroidsparts.features.glyph.engine

import java.util.concurrent.atomic.AtomicLong

/** Per-source counters. Driver acknowledgement is unavailable; these measure our calls. */
internal class GlyphStreamMetrics {
    val offered = AtomicLong()
    val writes = AtomicLong()
    /** Legacy successful stream count, retained separately from actual Binder sessions. */
    val sessions = AtomicLong()
    val writeNanos = AtomicLong()
    val peakWriteNanos = AtomicLong()
    val conflated = AtomicLong()
    val cancelled = AtomicLong()
    val failedWrites = AtomicLong()
    val duplicateWrites = AtomicLong()
    val brightness = AtomicLong()
    val openAttempts = AtomicLong()
    val opened = AtomicLong()
    val closeAttempts = AtomicLong()
    val closed = AtomicLong()
    @Volatile var closeReason: () -> String = { "cancelled" }
    @Volatile var transportFailed = false
    private var lastClosing = ""
    private val openings = mutableMapOf<String, Long>()
    private val closings = mutableMapOf<String, Long>()

    @Synchronized fun openingReason(): String = when {
        transportFailed -> "transport_retry"
        lastClosing.isEmpty() -> "eligible_request"
        lastClosing == "brightness_changed" -> "brightness_changed"
        lastClosing in setOf("call_preemption", "temporary_animation", "higher_persistent") -> "restored_after_preemption"
        lastClosing == "sustained_inactivity" -> "audio_activity_resumed"
        else -> "eligible_restart"
    }
    @Synchronized fun sessionOpened(reason: String = "eligible_request") {
        opened.incrementAndGet()
        openings[reason] = (openings[reason] ?: 0) + 1
    }
    @Synchronized fun sessionClosing() {
        closeAttempts.incrementAndGet()
        val reason = if (transportFailed) "transport_failure" else closeReason()
        lastClosing = reason
        closings[reason] = (closings[reason] ?: 0) + 1
    }
    @Synchronized fun reasons(): String = "open=$openings close=$closings"
    fun recordWrite(nanos: Long) {
        writes.incrementAndGet()
        writeNanos.addAndGet(nanos)
        peakWriteNanos.accumulateAndGet(nanos, ::maxOf)
    }
}
