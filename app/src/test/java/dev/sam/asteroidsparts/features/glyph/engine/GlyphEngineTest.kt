package dev.sam.asteroidsparts.features.glyph.engine

import org.junit.Test

class GlyphEngineTest {
    @Test fun resolvesPreviewSources() = GlyphEngineChecks.previewSources()
    @Test fun strictCsvParser() = GlyphEngineChecks.parser()
    @Test fun repeatAndReverseTiming() = GlyphEngineChecks.playback()
    @Test fun skipsExpiredFrames() = GlyphEngineChecks.dropsLateFrames()
    @Test fun clearsAfterWriteFailure() = GlyphEngineChecks.clearsOnFailure()
    @Test fun previewUsesRenderedFrames() = GlyphEngineChecks.previewFrames()
    @Test fun previewProjectsThreeStrips() = GlyphEngineChecks.stripProjection()
    @Test fun clearsAfterCancellation() = GlyphEngineChecks.clearsOnCancellation()
}
