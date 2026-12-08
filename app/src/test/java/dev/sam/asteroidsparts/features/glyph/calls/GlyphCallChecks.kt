package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings

internal object GlyphCallChecks {
    fun gating() {
        for (ringing in listOf(false, true)) for (master in listOf(false, true))
            for (calls in listOf(false, true)) for (saving in listOf(false, true))
                for (systemSaving in listOf(false, true)) {
                    val settings = GlyphSettings(enabled = master, callEnabled = calls, batterySaver = saving)
                    val policy = GlyphRuntimePolicy.evaluate(settings, systemSaving)
                    val config = CallPlaybackConfig.resolve(ringing, settings, policy)
                    check((config != null) == (ringing && master && calls && !(saving && systemSaving)))
                }
        check(CallPlaybackConfig.resolve(true, null, GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE) == null)
    }

    fun savedPatternAndBrightness() {
        val settings = GlyphSettings(callEnabled = true, callPattern = "Ripple", callReversed = true, brightnessLevel = 8)
        val policy = GlyphRuntimePolicy.evaluate(settings, false)
        check(CallPlaybackConfig.resolve(true, settings, policy) == CallPlaybackConfig("Ripple", true, 8))
        check(CallPlaybackConfig.resolve(false, settings, policy) == null)
        check(CallPlaybackConfig.resolve(true, settings.copy(callSync = false), policy) ==
            CallPlaybackConfig.resolve(true, settings, policy)) // fallback until ringtone sync is implemented
        check(!GlyphSettings().callEnabled)
    }
}
