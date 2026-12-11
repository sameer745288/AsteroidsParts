package dev.sam.asteroidsparts.features.glyph.progress

/** Numeric notification metadata only. No title, body or notification content is retained. */
internal data class ProgressNotificationSignal(
    val key: String,
    val packageName: String,
    val current: Int,
    val maximum: Int,
    val indeterminate: Boolean = false,
    val call: Boolean = false,
    val summary: Boolean = false,
)

internal data class NotificationProgress(val key: String, val current: Int, val maximum: Int) {
    init { require(maximum > 0 && current in 0 until maximum) }
    val fraction: Float get() = current.toFloat() / maximum
    val percent: Int get() = (current.toLong() * 100 / maximum).toInt()
}

internal data class NotificationProgressSnapshot(
    val activeCount: Int,
    val selected: NotificationProgress?,
)

/** Main-thread confined; retain the first eligible operation until completion/removal.
 * Updates to an existing key preserve insertion order; a fresh key joins the end.
 */
internal class NotificationProgressTracker(private val ownPackage: String) {
    private val active = linkedMapOf<String, NotificationProgress>()
    private var connected = false

    fun connect(existing: List<ProgressNotificationSignal>) {
        active.clear()
        connected = true
        existing.forEach(::post)
    }

    fun post(signal: ProgressNotificationSignal) {
        if (!connected) return
        // Ongoing/foreground-service notifications are intentionally eligible: many
        // real transfers use them. Unknown, indeterminate and completed values are not.
        if (signal.packageName == ownPackage || signal.call || signal.summary ||
            signal.indeterminate || signal.maximum <= 0 || signal.current < 0 ||
            signal.current >= signal.maximum) {
            active.remove(signal.key)
        } else {
            active[signal.key] = NotificationProgress(signal.key, signal.current, signal.maximum)
        }
    }

    fun remove(key: String) { active.remove(key) }

    fun disconnect() {
        connected = false
        active.clear()
    }

    fun snapshot(): NotificationProgressSnapshot =
        NotificationProgressSnapshot(active.size, active.values.firstOrNull())
}
