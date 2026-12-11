package dev.sam.asteroidsparts.features.glyph.progress

import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame

/** Keep the existing preview quantization and fixed right strip until strip selection is added. */
internal fun notificationProgressFrame(progress: NotificationProgress?, direction: GlyphFillDirection): GlyphFrame? =
    progress?.let { GlyphGeneratedPatterns.indicatorLevel(GlyphStrip.RIGHT, it.fraction, direction) }
