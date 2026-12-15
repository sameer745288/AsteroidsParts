package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings

/** Effective runtime permission to play, separate from saved user intent. */
internal sealed interface GlyphRuntimePolicy {
    data class Allowed(val brightnessLevel: Int) : GlyphRuntimePolicy
    enum class Blocked : GlyphRuntimePolicy {
        SETTINGS_UNAVAILABLE, MASTER_DISABLED, POWER_SAVE, SCHEDULE
    }

    companion object {
        fun evaluate(settings: GlyphSettings?, systemPowerSave: Boolean, paused: Boolean = settings?.schedule?.evaluate()?.paused == true): GlyphRuntimePolicy = when {
            settings == null -> Blocked.SETTINGS_UNAVAILABLE
            !settings.enabled -> Blocked.MASTER_DISABLED
            settings.batterySaver && systemPowerSave -> Blocked.POWER_SAVE
            paused -> Blocked.SCHEDULE
            else -> Allowed(settings.brightnessLevel)
        }
    }
}
