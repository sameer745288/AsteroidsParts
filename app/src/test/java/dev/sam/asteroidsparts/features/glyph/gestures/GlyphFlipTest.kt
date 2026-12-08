package dev.sam.asteroidsparts.features.glyph.gestures

import org.junit.Test

class GlyphFlipTest {
    @Test fun stablePostureAndHysteresis() = GlyphFlipChecks.stablePostureAndHysteresis()
    @Test fun movementAndGaps() = GlyphFlipChecks.movementAndGaps()
    @Test fun ringerOwnership() = GlyphFlipChecks.ringerOwnership()
    @Test fun ringerDefaults() = GlyphFlipChecks.ringerDefaults()
}
