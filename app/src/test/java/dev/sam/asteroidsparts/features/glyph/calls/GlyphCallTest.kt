package dev.sam.asteroidsparts.features.glyph.calls

import org.junit.Test

class GlyphCallTest {
    @Test fun contactOverrides() = GlyphCallChecks.contactOverrides()
    @Test fun duplicateCallerEvents() = GlyphCallChecks.duplicateCallerEvents()
    @Test fun stableContactRoute() = GlyphCallChecks.stableContactRoute()
    @Test fun gating() = GlyphCallChecks.gating()
    @Test fun savedPatternAndBrightness() = GlyphCallChecks.savedPatternAndBrightness()
}
