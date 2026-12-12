package dev.sam.asteroidsparts.features.glyph.audio.visualization

/** Absolute 30 Hz deadlines in monotonic milliseconds (33/34 ms cadence).
 * Late work skips expired slots. There is no catch-up loop or callback-rate coupling.
 */
internal class MusicRenderClock {
    private var origin: Long? = null
    private var slot = 1L
    private var lastRender: Long? = null
    var missedDeadlines = 0L
        private set
    var maximumLatenessMs = 0L
        private set
    var intervalCount = 0L
        private set
    var intervalTotalMs = 0L
        private set
    var minimumIntervalMs = Long.MAX_VALUE
        private set
    var maximumIntervalMs = 0L
        private set

    fun deadline(now: Long): Long {
        if (origin == null) { origin = now; slot = 1 }
        return checkNotNull(origin) + (slot * 1000 + 29) / 30
    }

    fun rendered(now: Long) {
        if (origin == null) { origin = now; slot = 0 }
        val due = deadline(now)
        maximumLatenessMs = maxOf(maximumLatenessMs, (now - due).coerceAtLeast(0))
        lastRender?.let {
            val delta = (now - it).coerceAtLeast(0)
            intervalCount++; intervalTotalMs += delta
            minimumIntervalMs = minOf(minimumIntervalMs, delta)
            maximumIntervalMs = maxOf(maximumIntervalMs, delta)
        }
        lastRender = now
        val next = maxOf(slot + 1, ((now - checkNotNull(origin)).coerceAtLeast(0) * 30 / 1000) + 1)
        missedDeadlines += (next - slot - 1).coerceAtLeast(0)
        if (now >= due) slot = next
    }

    fun idle() { origin = null; slot = 1; lastRender = null }
}
