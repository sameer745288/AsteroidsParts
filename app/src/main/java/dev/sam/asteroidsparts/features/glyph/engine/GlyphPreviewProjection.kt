package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile

/** Reference Phone (3a) preview grouping, not a per-LED rendering. */
internal data class GlyphStripIntensities(val upperLeft: Float, val right: Float, val lowerLeft: Float)

internal fun GlyphFrame.previewStrips(brightness: Float): GlyphStripIntensities {
    val channels = copyChannels()
    val scale = (0.25f + brightness.coerceIn(0f, 1f) * 0.75f) / Phone3aGlyphProfile.FRAME_MAX
    fun peak(start: Int, end: Int): Float = (start..end).maxOf { channels[it] } * scale
    return GlyphStripIntensities(peak(0, 10), peak(11, 30), peak(31, 35))
}
