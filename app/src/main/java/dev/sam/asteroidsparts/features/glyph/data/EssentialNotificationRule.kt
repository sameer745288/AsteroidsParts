package dev.sam.asteroidsparts.features.glyph.data

/** Saved user intent. Package identifiers, never display labels, identify applications. */
internal data class EssentialNotificationRule(
    val id: String,
    val name: String,
    val apps: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
) {
    val valid: Boolean get() = id.isNotBlank() && name.isNotBlank() &&
        apps.all { it.isNotBlank() } && keywords.all { it.isNotBlank() } &&
        (apps.isNotEmpty() || keywords.isNotEmpty())

    /** Empty fields are wildcards; populated fields are ANDed, entries within a field ORed. */
    fun matches(packageName: String, text: List<String>): Boolean = valid &&
        (apps.isEmpty() || packageName in apps) &&
        (keywords.isEmpty() || keywords.any { keyword ->
            text.any { it.contains(keyword, ignoreCase = true) }
        })
}
