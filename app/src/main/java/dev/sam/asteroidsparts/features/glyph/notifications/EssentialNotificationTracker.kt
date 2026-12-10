package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationRule
import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationTimeout

/** Only active notification metadata and text; never serialized or logged. */
internal class EssentialNotificationSignal(
    val key: String,
    val packageName: String,
    val channelId: String? = null,
    val text: List<String> = emptyList(),
    val call: Boolean = false,
    val ongoing: Boolean = false,
    val summary: Boolean = false,
    val postedAtElapsedMillis: Long = 0L,
)

/** Main-thread confined; replacing a key also replaces its old matching state. */
internal class EssentialNotificationTracker(private val ownPackage: String) {
    private val active = mutableMapOf<String, EssentialNotificationSignal>()
    private var connected = false

    fun connect(existing: List<EssentialNotificationSignal>) {
        active.clear()
        connected = true
        existing.forEach(::post)
    }

    fun post(signal: EssentialNotificationSignal) {
        if (!connected) return
        if (signal.packageName == ownPackage || signal.call || signal.ongoing || signal.summary) {
            active.remove(signal.key)
        } else {
            active[signal.key] = signal
        }
    }

    fun remove(key: String) { active.remove(key) }

    fun disconnect() {
        connected = false
        active.clear()
    }

    /** Preserve matching state after expiry, but only request light for fresh matches. */
    fun lighting(rules: List<EssentialNotificationRule>, timeout: EssentialNotificationTimeout,
        nowElapsedMillis: Long): EssentialLightingState {
        val matching = matchingKeys(rules)
        val duration = timeout.durationMillis ?: return EssentialLightingState(matching, null)
        val fresh = matching.mapNotNull { key ->
            val deadline = checkNotNull(active[key]).postedAtElapsedMillis + duration
            if (deadline > nowElapsedMillis) key to deadline else null
        }
        return EssentialLightingState(fresh.mapTo(mutableSetOf()) { it.first }, fresh.minOfOrNull { it.second })
    }

    fun matchingKeys(rules: List<EssentialNotificationRule>): Set<String> =
        if (!connected || rules.isEmpty()) emptySet() else active.values
            .filter { signal -> rules.any { it.matches(signal.packageName, signal.text) } }
            .mapTo(mutableSetOf()) { it.key }
}

internal data class EssentialLightingState(val keys: Set<String>, val nextDeadlineElapsedMillis: Long?)
