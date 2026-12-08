package dev.sam.asteroidsparts.features.glyph.charging

import org.junit.Test

class GlyphChargingTest {
    @Test fun connectionEdges() { GlyphChargingChecks.connectionEdges() }
    @Test fun invalidBatteryReading() { GlyphChargingChecks.invalidBatteryReading() }
    @Test fun actualPercentageAndDirections() { GlyphChargingChecks.actualPercentageAndDirections() }
    @Test fun busyEventDoesNotQueue() { GlyphChargingChecks.busyEventDoesNotQueue() }
}
