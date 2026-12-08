package dev.sam.asteroidsparts.features.glyph.calls

import org.junit.Test

class GlyphCallTest {
    @Test fun gating() = GlyphCallChecks.gating()
    @Test fun savedPatternAndBrightness() = GlyphCallChecks.savedPatternAndBrightness()
}
