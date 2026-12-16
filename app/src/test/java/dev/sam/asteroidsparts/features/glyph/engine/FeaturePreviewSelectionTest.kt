package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import org.junit.Test

class FeaturePreviewSelectionTest {
    @Test fun independentFeatureSelectionsResolveFromTheirOwnSavedSettings() {
        val saved = GlyphSettings(callPattern = "Dolphin", notificationPattern = "Sharp", flipPattern = "Default",
            chargingStrip = GlyphStrip.LOWER_LEFT, progressStrip = GlyphStrip.RIGHT)
        val edited = saved.copy(notificationPattern = "Hum")
        check(GlyphPreviewSource.resolve("call", edited.callPattern).path == "glyph/call/Dolphin.csv")
        check(GlyphPreviewSource.resolve("notification", edited.notificationPattern).path == "glyph/notification/Hum.csv")
        check(GlyphPreviewSource.resolve("flip", edited.flipPattern, edited.notificationPattern).path == "glyph/flip.csv")
        check(edited.chargingStrip == GlyphStrip.LOWER_LEFT && edited.progressStrip == GlyphStrip.RIGHT)
        check(edited.volumeIndicatorStyle == saved.volumeIndicatorStyle)
        check(edited.musicVisualizerMode == saved.musicVisualizerMode)
    }

    @Test fun explicitFlipInheritanceIsNotAnAccidentalPreviewLeak() {
        val saved = GlyphSettings(flipPattern = "Use notification animation (forwards-reverse)", notificationPattern = "Hum")
        check(GlyphPreviewSource.resolve("flip", saved.flipPattern, saved.notificationPattern) ==
            GlyphPreviewSource("glyph/notification/Hum.csv", true))
        val independent = saved.copy(flipPattern = "Sharp", notificationPattern = "Hum")
        check(GlyphPreviewSource.resolve("flip", independent.flipPattern, independent.notificationPattern) ==
            GlyphPreviewSource("glyph/notification/Sharp.csv"))
    }
}
