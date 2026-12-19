package dev.sam.asteroidsparts.features.glyph.gestures

/** Nothing's on-change "screen_upward" wake-up sensor. The hardware debounces the posture. */
internal class ScreenFacingDetector {
    private var faceDown = false

    /** Returns an edge only, like [FlipDetector]. Any other posture counts as lifted. */
    fun sample(value: Float): Boolean? {
        val next = value == FACE_DOWN
        if (next == faceDown) return null
        faceDown = next
        return next
    }

    fun reset() { faceDown = false }

    companion object {
        const val SENSOR_TYPE = 65538
        const val FACE_DOWN = 2f
    }
}
