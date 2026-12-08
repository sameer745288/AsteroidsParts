package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings

/** Classification requires no notification title, text, sender or message contents. */
internal data class NotificationSignal(
    val packageName: String,
    val call: Boolean,
    val ongoing: Boolean,
    val summary: Boolean,
    val alerting: Boolean,
    val interruptionAllowed: Boolean,
    val channelId: String? = null,
) {
    val eligible: Boolean get() = !call && !ongoing && !summary && alerting && interruptionAllowed
}

/** Once per active key. Existing notifications are seeded when the listener connects. */
internal class NotificationDeduplicator(private val capacity: Int = 4096) {
    private val active = HashSet<String>()
    fun seed(keys: Iterable<String>) { active.clear(); keys.forEach { firstPost(it) } }
    fun firstPost(key: String): Boolean = active.size < capacity && active.add(key)
    fun remove(key: String) { active.remove(key) }
    fun clear() { active.clear() }
}

internal data class NotificationPlaybackConfig(val pattern: String, val reverse: Boolean) {
    companion object {
        fun resolve(signal: NotificationSignal, settings: GlyphSettings?, policy: GlyphRuntimePolicy): NotificationPlaybackConfig? {
            if (!signal.eligible || settings == null || !settings.enabled || !settings.notificationEnabled ||
                policy !is GlyphRuntimePolicy.Allowed) return null
            val rule = settings.notificationApps[signal.packageName]?.takeIf { it.enabled } ?: return null
            val channel = signal.channelId?.let(rule.channels::get)
            if (channel?.enabled == false) return null
            val channelPattern = channel?.pattern
            if (channelPattern != null) return NotificationPlaybackConfig(channelPattern, channel.reverse)
            return if (rule.pattern == null) NotificationPlaybackConfig(settings.notificationPattern, settings.notificationReversed)
            else NotificationPlaybackConfig(rule.pattern, rule.reverse)
        }
    }
}
