package dev.sam.asteroidsparts.features.glyph.calls

import org.junit.Test

class GlyphVoipTest {
    @Test fun classify() = GlyphVoipChecks.classify()
    @Test fun lifecycle() = GlyphVoipChecks.lifecycle()
    @Test fun policyAndRules() = GlyphVoipChecks.policyAndRules()
    @Test fun stableRoute() = GlyphVoipChecks.stableRoute()
}
