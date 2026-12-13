package dev.sam.asteroidsparts.features.glyph.volume

import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlin.math.roundToInt

/** Independent saved volume projection. Brightness is applied only by the transport. */
internal enum class VolumeIndicatorStyle(val label: String, val description: String) {
    FRACTIONAL_FILL("Fractional fill", "Smooth volume transitions with partial LED brightness."),
    ROUNDED_FILL("Rounded fill", "Uniform brightness with whole-LED steps.");

    /** Shared by authoritative live readings, the simulated preview and stepped diagnostics. */
    fun frame(strip: GlyphStrip, fraction: Float): GlyphFrame {
        require(fraction.isFinite() && fraction in 0f..1f)
        return when (this) {
            FRACTIONAL_FILL -> GlyphGeneratedPatterns.level(strip, fraction)
            ROUNDED_FILL -> {
                val count = strip.channels.count()
                val lit = (fraction * count).roundToInt().coerceIn(if (fraction > 0f) 1 else 0, count)
                GlyphGeneratedPatterns.indicatorLevel(strip, lit.toFloat() / count)
            }
        }
    }
}
