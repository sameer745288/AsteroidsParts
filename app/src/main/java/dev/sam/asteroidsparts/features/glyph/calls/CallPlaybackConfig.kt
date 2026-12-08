package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy

/** No caller identity or number is needed for global call animations. */
internal data class CallPlaybackConfig(val pattern: String, val reverse: Boolean, val brightness: Int) {
    companion object {
        fun resolve(ringing: Boolean, settings: GlyphSettings?, policy: GlyphRuntimePolicy): CallPlaybackConfig? {
            if (!ringing || settings == null || !settings.enabled || !settings.callEnabled ||
                policy !is GlyphRuntimePolicy.Allowed) return null
            return CallPlaybackConfig(settings.callPattern, settings.callReversed, policy.brightnessLevel)
        }
    }
}
