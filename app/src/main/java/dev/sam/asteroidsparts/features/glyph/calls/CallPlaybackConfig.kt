package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy

/** Resolve a contact override when identity is available; otherwise use global settings. */
internal data class CallPlaybackConfig(val pattern: String, val reverse: Boolean, val brightness: Int,
    val sync: Boolean = false, val contactKey: String? = null) {
    companion object {
        fun resolve(ringing: Boolean, settings: GlyphSettings?, policy: GlyphRuntimePolicy, contactKey: String? = null): CallPlaybackConfig? {
            if (!ringing || settings == null || !settings.enabled || !settings.callEnabled ||
                policy !is GlyphRuntimePolicy.Allowed) return null
            val rule = contactKey?.let(settings.contactCalls::get)
            return CallPlaybackConfig(rule?.pattern ?: settings.callPattern,
                rule?.reverse ?: settings.callReversed, policy.brightnessLevel,
                sync = rule == null && settings.callSync,
                contactKey = contactKey.takeIf { rule == null && settings.callSync })
        }
    }
}
