package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile

internal data class GlyphStripIntensities(val upperLeft: Float, val right: Float, val lowerLeft: Float)

/** Preserve every channel; brightness is the existing visual tint scale. */
internal fun GlyphFrame.previewChannels(brightness: Float): List<Float> {
    val scale = (0.25f + brightness.coerceIn(0f, 1f) * 0.75f) / Phone3aGlyphProfile.FRAME_MAX
    return copyChannels().map { it * scale }
}

internal fun GlyphFrame.previewStrips(brightness: Float): GlyphStripIntensities {
    val channels = previewChannels(brightness)
    fun peak(strip: GlyphStrip): Float = strip.channels.maxOf { channels[it] }
    return GlyphStripIntensities(peak(GlyphStrip.UPPER_LEFT), peak(GlyphStrip.RIGHT), peak(GlyphStrip.LOWER_LEFT))
}
