package dev.sam.asteroidsparts.features.glyph.calls

import org.junit.Test

class EmbeddedGlyphRingtoneTest {
    @Test fun compatibleMetadata() = EmbeddedGlyphRingtoneChecks.compatibleMetadata()
    @Test fun unsupportedAndInvalid() = EmbeddedGlyphRingtoneChecks.unsupportedAndInvalid()
}
