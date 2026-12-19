package dev.sam.asteroidsparts.features.glyph.charging

/** Back-and-forth movement only, so a bump, a lift or putting the phone down is not a shake.
 * Acceleration is in m/s². No Android dependencies. */
internal class ShakeDetector {
    private var lastTime: Long? = null
    private val gravity = FloatArray(3)
    private val stroke = FloatArray(3)
    private var strokes = 0
    private var firstStroke = 0L
    private var lastStroke = 0L
    private var quietUntil = Long.MIN_VALUE

    /** True once per shake. */
    fun sample(timeNanos: Long, x: Float, y: Float, z: Float): Boolean {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) { reset(); return false }
        val last = lastTime
        if (last != null && timeNanos <= last) return false
        lastTime = timeNanos
        if (last == null || timeNanos - last > MAX_GAP) {
            gravity[0] = x; gravity[1] = y; gravity[2] = z
            strokes = 0
            return false
        }
        // Time-based smoothing keeps the estimate independent of the delivered rate.
        val elapsed = (timeNanos - last).toFloat()
        val weight = elapsed / (GRAVITY_TIME + elapsed)
        gravity[0] += weight * (x - gravity[0])
        gravity[1] += weight * (y - gravity[1])
        gravity[2] += weight * (z - gravity[2])
        if (timeNanos < quietUntil) return false

        val dx = x - gravity[0]
        val dy = y - gravity[1]
        val dz = z - gravity[2]
        if (strokes > 0 && timeNanos - firstStroke > WINDOW) strokes = 0
        if (dx * dx + dy * dy + dz * dz < THRESHOLD * THRESHOLD) return false
        if (strokes > 0) {
            val reversed = dx * stroke[0] + dy * stroke[1] + dz * stroke[2] < 0f
            if (!reversed || timeNanos - lastStroke < MIN_STROKE) return false
        } else {
            firstStroke = timeNanos
        }
        stroke[0] = dx; stroke[1] = dy; stroke[2] = dz
        lastStroke = timeNanos
        if (++strokes < STROKES) return false
        strokes = 0
        quietUntil = timeNanos + COOLDOWN
        return true
    }

    fun reset() { lastTime = null; strokes = 0; quietUntil = Long.MIN_VALUE }

    private companion object {
        const val THRESHOLD = 10f
        const val STROKES = 4
        const val MIN_STROKE = 50_000_000L
        const val WINDOW = 1_500_000_000L
        const val COOLDOWN = 1_000_000_000L
        const val MAX_GAP = 500_000_000L
        const val GRAVITY_TIME = 400_000_000f
    }
}
