package dev.sam.asteroidsparts.features.glyph.data

/** Absent rule inherits the app. A null pattern inherits the app's effective animation. */
internal data class ChannelNotificationRule(
    val enabled: Boolean = true,
    val pattern: String? = null,
    val reverse: Boolean = false,
)

/** Metadata only: no notification body, sender or event history. */
internal data class ObservedNotificationChannel(val packageName: String, val id: String, val label: String)

internal object NotificationChannelCatalog {
    const val MAX_ID_LENGTH = 1000
    private const val MAX_PACKAGES = 512
    private const val MAX_CHANNELS_PER_PACKAGE = 128

    fun merge(existing: Map<String, Map<String, String>>, observations: List<ObservedNotificationChannel>): Map<String, Map<String, String>> {
        val changed = LinkedHashMap<String, MutableMap<String, String>>()
        for ((pkg, id, rawLabel) in observations) {
            if (pkg.isBlank() || pkg.length > 255 || id.isBlank() || id.length > MAX_ID_LENGTH) continue
            val channels = changed[pkg] ?: existing[pkg].orEmpty()
            if (pkg !in existing && pkg !in changed &&
                existing.size + changed.keys.count { it !in existing } >= MAX_PACKAGES) continue
            if (id !in channels && channels.size >= MAX_CHANNELS_PER_PACKAGE) continue
            val label = rawLabel.take(256).ifBlank { id.take(256) }
            // A fallback ID must not overwrite a known human-readable label.
            if (channels[id] == label || (rawLabel.isBlank() && id in channels)) continue
            changed.getOrPut(pkg) { channels.toMutableMap() }[id] = label
        }
        return if (changed.isEmpty()) existing else existing + changed.mapValues { it.value.toMap() }
    }
}
