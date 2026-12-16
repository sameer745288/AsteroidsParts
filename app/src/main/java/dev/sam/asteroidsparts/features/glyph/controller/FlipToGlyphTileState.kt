package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings

/** The tile edits saved intent, not sensor registration or current LED output. */
internal fun toggleFlipToGlyph(settings: GlyphSettings): GlyphSettings =
    settings.copy(flipToGlyphEnabled = !settings.flipToGlyphEnabled)

internal data class FlipToGlyphTileState(val enabled: Boolean?, val subtitle: String)

internal fun flipToGlyphTileState(
    settings: GlyphSettings?,
    policy: GlyphRuntimePolicy,
    loading: Boolean = false,
): FlipToGlyphTileState {
    if (settings == null) return FlipToGlyphTileState(null, if (loading) "Loading…" else "Unavailable")
    val enabled = settings.flipToGlyphEnabled
    val subtitle = when {
        !enabled -> "Off"
        !settings.enabled -> "Glyph lights off"
        policy == GlyphRuntimePolicy.Blocked.MASTER_DISABLED -> "Glyph lights off"
        policy == GlyphRuntimePolicy.Blocked.SCHEDULE -> "Paused by schedule"
        policy == GlyphRuntimePolicy.Blocked.POWER_SAVE -> "Battery Saver"
        policy is GlyphRuntimePolicy.Allowed -> "On"
        else -> "Updating…"
    }
    return FlipToGlyphTileState(enabled, subtitle)
}
