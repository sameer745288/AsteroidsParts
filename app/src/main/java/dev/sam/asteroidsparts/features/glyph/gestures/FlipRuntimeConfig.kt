package dev.sam.asteroidsparts.features.glyph.gestures

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.FlipRingerMode
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource

/** Only effective Flip settings can invalidate posture, animation or ringer ownership. */
internal data class FlipRuntimeConfig(
    val pattern: String?,
    val notificationPattern: String?,
    val ringer: FlipRingerMode,
) {
    companion object {
        fun from(settings: GlyphSettings?, policy: GlyphRuntimePolicy): FlipRuntimeConfig? {
            if (settings == null || !settings.enabled || !settings.flipToGlyphEnabled ||
                policy !is GlyphRuntimePolicy.Allowed) return null
            val pattern = settings.flipPattern.takeIf { settings.flipAnimationEnabled }
            return FlipRuntimeConfig(
                pattern,
                settings.notificationPattern.takeIf { pattern == GlyphPreviewSource.FORWARD_REVERSE },
                settings.flipRingerMode,
            )
        }
    }
}
