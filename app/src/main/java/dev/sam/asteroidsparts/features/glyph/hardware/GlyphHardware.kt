package dev.sam.asteroidsparts.features.glyph.hardware

/** Blocking output boundary. A session owns one instance and calls it off the UI thread. */
internal interface GlyphHardware {
    fun render(frame: GlyphFrame, brightnessLevel: Int)
    fun renderIfCurrent(frame: GlyphFrame, brightnessLevel: Int, current: () -> Boolean): Boolean {
        if (!current()) return false
        render(frame, brightnessLevel)
        return true
    }
    fun clear()
}
