package dev.sam.asteroidsparts.features.glyph.data

import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip

internal object GlyphSettingsChecks {
    fun defaults() {
        val settings = GlyphSettings()
        check(settings.enabled && settings.brightnessLevel == 3)
        check(!settings.batterySaver && !settings.flipToGlyphEnabled && !settings.chargingEnabled)
        check(settings.chargingStrip == GlyphStrip.UPPER_LEFT)
        check(settings.progressStrip == GlyphStrip.RIGHT)
        check(!settings.progressEnabled && !settings.mediaProgressEnabled && !settings.volumeIndicatorEnabled)
        check(settings.chargingDirection == GlyphFillDirection.FORWARD)
        check(settings.progressDirection == GlyphFillDirection.FORWARD)
    }

    fun directions() {
        val settings = GlyphSettings().copy(chargingDirection = GlyphFillDirection.REVERSE)
        check(settings.progressDirection == GlyphFillDirection.FORWARD)
        val progress = settings.copy(progressDirection = GlyphFillDirection.REVERSE)
        check(progress.chargingDirection == GlyphFillDirection.REVERSE)
        GlyphFillDirection.entries.forEach { check(GlyphFillDirection.restore(it.name) == it) }
        check(GlyphFillDirection.restore(null) == GlyphFillDirection.FORWARD)
        check(GlyphFillDirection.restore("unknown") == GlyphFillDirection.FORWARD)
    }

    fun brightness() {
        val levels = listOf(31, 62, 93, 124, 155, 186, 217, 255)
        levels.forEachIndexed { index, value ->
            check(GlyphSettings(brightnessLevel = index + 1).brightness == value / 255f)
            check(GlyphSettings.restoreBrightness(index + 1) == index + 1)
        }
        for (bad in listOf(Int.MIN_VALUE, -1, 0, 9, Int.MAX_VALUE)) {
            check(GlyphSettings.restoreBrightness(bad) == 3)
            check(runCatching { GlyphSettings(brightnessLevel = bad) }.isFailure)
        }
        check(GlyphSettings.restoreBrightness(null) == 3)
    }

    fun progressStripRestoration() {
        GlyphStrip.entries.forEach { check(GlyphSettings.restoreProgressStrip(it.name) == it) }
        check(GlyphSettings.restoreProgressStrip(null) == GlyphStrip.RIGHT)
        check(GlyphSettings.restoreProgressStrip("unknown") == GlyphStrip.RIGHT)
        val saved = GlyphSettings().copy(progressStrip = GlyphStrip.LOWER_LEFT)
        check(saved.chargingStrip == GlyphStrip.UPPER_LEFT)
        check(saved.copy(chargingStrip = GlyphStrip.RIGHT).progressStrip == GlyphStrip.LOWER_LEFT)
    }

    fun stripRestoration() {
        GlyphStrip.entries.forEach { check(GlyphSettings.restoreStrip(it.name) == it) }
        check(GlyphSettings.restoreStrip(null) == GlyphStrip.UPPER_LEFT)
        check(GlyphSettings.restoreStrip("unknown") == GlyphStrip.UPPER_LEFT)
    }
}
