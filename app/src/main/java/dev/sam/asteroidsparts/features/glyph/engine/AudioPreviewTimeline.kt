package dev.sam.asteroidsparts.features.glyph.engine

/** Audio position is authoritative. A late tick jumps straight to the due frame;
 * never rewind on clock jitter and never hold the final frame beyond its interval. */
internal class AudioPreviewTimeline(private val frameCount: Int) {
    init { require(frameCount in 1..30 * GlyphAnimation.FPS) }
    private var last = -1

    /** null means unchanged; frameCount is the terminal off frame. */
    fun advance(positionMs: Int): Int? {
        val due = (positionMs.coerceAtLeast(0).toLong() * GlyphAnimation.FPS / 1000)
            .coerceAtMost(frameCount.toLong()).toInt()
        if (due <= last) return null
        last = due
        return due
    }

    companion object {
        private const val RESTART_MS = 250

        /** Tones tagged ANDROID_LOOP restart by themselves and never report completion.
         * A large backwards jump is the next pass; a small one is clock jitter. */
        fun restarted(previousMs: Int, positionMs: Int) = previousMs - positionMs > RESTART_MS
    }
}
