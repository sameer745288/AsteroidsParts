package dev.sam.asteroidsparts.features.glyph.hardware

/** Blocking output boundary. The future engine owns one instance and calls it off the UI thread. */
internal interface GlyphHardware {
    fun render(frame: GlyphFrame, brightnessLevel: Int)
    fun clear()
}
