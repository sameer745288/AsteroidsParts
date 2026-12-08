package dev.sam.asteroidsparts.features.glyph.engine

import org.junit.Test

class GlyphGeneratedTest {
    @Test fun isolatesStripAndScalesLevel() = GlyphGeneratedChecks.stripIsolation()
    @Test fun reversesSpatialFillWithoutReversingTime() = GlyphGeneratedChecks.reverseFill()
    @Test fun representsProgressWithWholeChannels() = GlyphGeneratedChecks.indicatorLength()
    @Test fun generatesProgressAndVolumeTimeline() = GlyphGeneratedChecks.indicatorTiming()
    @Test fun syntheticWaveformMatchesFrames() = GlyphGeneratedChecks.waveform()
    @Test fun awakeningUsesStaggeredStrips() = GlyphGeneratedChecks.awakening()
}
