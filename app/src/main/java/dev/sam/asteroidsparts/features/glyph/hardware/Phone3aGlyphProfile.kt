package dev.sam.asteroidsparts.features.glyph.hardware

/** Reference Phone (3a) driver contract; independent of UI and feature policies. */
internal object Phone3aGlyphProfile {
    const val CHANNEL_COUNT = 36
    const val FRAME_MAX = 4095
    const val DRIVER_MAX = 255
    const val MODE_REFRESH_MS = 1_000L

    private val brightnessSteps = intArrayOf(31, 62, 93, 124, 155, 186, 217, DRIVER_MAX)
    const val BRIGHTNESS_LEVEL_COUNT = 8

    fun driverBrightness(level: Int): Int {
        require(level in 1..BRIGHTNESS_LEVEL_COUNT) { "Brightness level must be 1..8" }
        return brightnessSteps[level - 1]
    }
}
