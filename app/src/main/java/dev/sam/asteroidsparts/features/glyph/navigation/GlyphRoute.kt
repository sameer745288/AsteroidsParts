package dev.sam.asteroidsparts.features.glyph.navigation

/** Immutable, Intent-safe route for one native Activity window. */
internal data class GlyphRoute private constructor(val segments: List<String>) {
    fun value(slot: String): String? = segments.firstOrNull { it.substringBefore('=') == slot }
        ?.substringAfter('=')

    fun child(slot: String, value: String): GlyphRoute =
        from(segments + "$slot=$value") ?: error("Invalid Glyph route: $slot=$value")

    companion object {
        val Root = GlyphRoute(emptyList())

        /** Validate the route grammar before rendering a restored Activity. */
        fun from(segments: List<String>): GlyphRoute? {
            var allowed = setOf("category")
            for (segment in segments) {
                val slot = segment.substringBefore('=')
                val value = segment.substringAfter('=', "")
                if (slot !in allowed || value.isEmpty()) return null
                val index = value.toIntOrNull()
                allowed = when (slot) {
                    "category" -> when (value) {
                        "Calls" -> setOf("call-pattern", "contacts", "call-apps", "call-app")
                        "Notifications" -> setOf("notification-pattern", "notification-apps", "notification-app", "essential")
                        "Flip to Glyph" -> setOf("flip-pattern")
                        "Progress" -> setOf("media-apps")
                        "Charging & progress" -> setOf("legacy-media-apps")
                        "Charging", "Music & audio", "Schedules", "Auto Generator" -> emptySet()
                        else -> return null
                    }
                    "contacts" -> if (value == "1") setOf("contact") else return null
                    "contact" -> if ((index != null && index >= 0) ||
                        (value.startsWith("key:") && value.length in 5..4096)) setOf("contact-pattern") else return null
                    "call-apps" -> if (value == "1") setOf("call-app") else return null
                    "call-app" -> if ((index != null && index >= 0) ||
                        (value.startsWith("pkg:") && value.length in 5..260 &&
                            value.removePrefix("pkg:").matches(Regex("[A-Za-z0-9_.]+")))) setOf("call-app-pattern") else return null
                    "notification-apps" -> if (value == "1") setOf("notification-app") else return null
                    "notification-app" -> if ((index != null && index >= 0) ||
                        (value.startsWith("pkg:") && value.length in 5..260 &&
                            value.removePrefix("pkg:").matches(Regex("[A-Za-z0-9_.]+")))) setOf("notification-editor", "notification-channels") else return null
                    "notification-channels" -> if (value == "1") setOf("notification-channel") else return null
                    "notification-channel" -> if (value.startsWith("channel:") &&
                        value.removePrefix("channel:").isNotBlank() && value.length <= 1008)
                        setOf("notification-editor-pattern") else return null
                    "notification-editor" -> if (index == -2 || (index != null && index >= 0))
                        setOf("notification-editor-pattern") else return null
                    "essential" -> if (value == "1") setOf("essential-rule") else return null
                    "essential-rule" -> if (index != null && index >= -1) setOf("essential-apps") else return null
                    // All remaining slots are leaf pickers.
                    else -> if (value == "1") emptySet() else return null
                }
            }
            return GlyphRoute(segments.toList())
        }
    }
}
