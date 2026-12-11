package dev.sam.asteroidsparts.features.glyph.progress

/** Retain the last selected transfer briefly only after its notification disappears.
 * Explicit updates, policy changes and listener resets never extend that deadline.
 * Main-thread confined; times are elapsed realtime, not wall clock.
 */
internal class NotificationProgressGrace(private val graceMs: Long = 2_000L) {
    private var retained: NotificationProgress? = null
    var deadlineMs: Long? = null
        private set

    fun removed(previous: NotificationProgress?, key: String, nowMs: Long) {
        if (previous?.key != key) return
        retained = previous
        deadlineMs = nowMs + graceMs
    }

    fun posted(key: String) {
        if (retained?.key == key) reset()
    }

    fun resolve(active: NotificationProgress?, enabled: Boolean, nowMs: Long): NotificationProgress? {
        if (!enabled || active != null || deadlineMs?.let { nowMs >= it } != false) reset()
        return if (enabled) active ?: retained else null
    }

    fun reset() { retained = null; deadlineMs = null }
}
