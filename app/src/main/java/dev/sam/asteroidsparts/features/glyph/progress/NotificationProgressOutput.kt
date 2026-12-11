package dev.sam.asteroidsparts.features.glyph.progress

import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame

/** Use the same strip, direction and whole-LED quantization as the progress preview. */
internal fun notificationProgressFrame(
    progress: NotificationProgress?, strip: GlyphStrip, direction: GlyphFillDirection,
): GlyphFrame? = progress?.let { GlyphGeneratedPatterns.indicatorLevel(strip, it.fraction, direction) }
