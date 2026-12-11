package dev.sam.asteroidsparts.features.glyph.data

import org.junit.Test

class GlyphSettingsTest {
    @Test fun defaultsMatchExistingUi() = GlyphSettingsChecks.defaults()
    @Test fun brightnessUsesDriverProfile() = GlyphSettingsChecks.brightness()
    @Test fun independentDirectionsAndRestoration() = GlyphSettingsChecks.directions()
    @Test fun restoreIndependentProgressStrip() = GlyphSettingsChecks.progressStripRestoration()
    @Test fun restoreChargingStrip() = GlyphSettingsChecks.stripRestoration()
}
