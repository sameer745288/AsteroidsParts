package dev.sam.asteroidsparts.features.glyph.hardware

import org.junit.Test

class GlyphHardwareTest {
    @Test fun validatesAndSnapshotsFrames() = GlyphHardwareChecks.frameValidationAndSnapshot()
    @Test fun scalesAllBrightnessLevels() = GlyphHardwareChecks.brightnessAndChannelOrder()
    @Test fun refreshesModeAndClears() = GlyphHardwareChecks.modeRefreshAndClear()
    @Test fun propagatesFailuresAndRetries() = GlyphHardwareChecks.failuresPropagateAndRetryMode()
    @Test fun neverCreatesMissingNodes() = GlyphHardwareChecks.missingNodeIsNotCreated()
}
