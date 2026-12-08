package dev.sam.asteroidsparts.features.glyph.data

/** Null pattern inherits global pattern and reverse preference. */
internal data class AppNotificationRule(
    val enabled: Boolean = false,
    val pattern: String? = null,
    val reverse: Boolean = false,
    val channels: Map<String, ChannelNotificationRule> = emptyMap(),
)
