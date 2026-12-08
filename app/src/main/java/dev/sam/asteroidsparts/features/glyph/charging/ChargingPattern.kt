package dev.sam.asteroidsparts.features.glyph.charging

import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip

/** Fill to the actual battery fraction over two seconds, hold one second, then engine clears. */
internal fun chargingPattern(
    strip: GlyphStrip,
    direction: GlyphFillDirection,
    fraction: Float,
): GlyphAnimation {
    require(fraction.isFinite() && fraction in 0f..1f)
    return GlyphAnimation(List(180) { index ->
        GlyphGeneratedPatterns.indicatorLevel(strip, fraction * (index / 119f).coerceIn(0f, 1f), direction)
    })
}
