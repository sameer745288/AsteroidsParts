package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.FlipRingerMode
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import org.junit.Test

class FlipToGlyphTileStateTest {
    private val allowed = GlyphRuntimePolicy.Allowed(3)

    @Test fun togglePreservesEveryOtherPreference() {
        val saved = GlyphSettings(enabled = false, flipAnimationEnabled = true,
            flipPattern = "Sharp", flipRingerMode = FlipRingerMode.SILENT,
            callEnabled = true, notificationEnabled = true, brightnessLevel = 7)
        val on = toggleFlipToGlyph(saved)
        check(on == saved.copy(flipToGlyphEnabled = true))
        check(toggleFlipToGlyph(on) == saved)
    }

    @Test fun unavailableAndLoadingAreNotToggleable() {
        check(flipToGlyphTileState(null, allowed, true) == FlipToGlyphTileState(null, "Loading…"))
        check(flipToGlyphTileState(null, allowed) == FlipToGlyphTileState(null, "Unavailable"))
    }

    @Test fun savedOffWinsOverPolicy() {
        for (policy in GlyphRuntimePolicy.Blocked.entries + allowed) {
            check(flipToGlyphTileState(GlyphSettings(), policy) == FlipToGlyphTileState(false, "Off"))
        }
    }

    @Test fun savedOnRemainsActiveDuringPolicyPauses() {
        val saved = GlyphSettings(flipToGlyphEnabled = true)
        check(flipToGlyphTileState(saved, allowed) == FlipToGlyphTileState(true, "On"))
        check(flipToGlyphTileState(saved, GlyphRuntimePolicy.Blocked.SCHEDULE) == FlipToGlyphTileState(true, "Paused by schedule"))
        check(flipToGlyphTileState(saved, GlyphRuntimePolicy.Blocked.POWER_SAVE) == FlipToGlyphTileState(true, "Battery Saver"))
        check(flipToGlyphTileState(saved.copy(enabled = false), allowed) == FlipToGlyphTileState(true, "Glyph lights off"))
        check(flipToGlyphTileState(saved, GlyphRuntimePolicy.Blocked.MASTER_DISABLED) == FlipToGlyphTileState(true, "Glyph lights off"))
        check(flipToGlyphTileState(saved, GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE) == FlipToGlyphTileState(true, "Updating…"))
    }
}
