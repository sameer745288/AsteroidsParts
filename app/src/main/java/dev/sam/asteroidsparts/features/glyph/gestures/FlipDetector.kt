package dev.sam.asteroidsparts.features.glyph.gestures

import kotlin.math.sqrt

/** Timestamp-based posture hysteresis; no Android dependencies. Acceleration is in m/s². */
internal class FlipDetector {
    private var candidateSince: Long? = null
    private var lastTime: Long? = null
    private var previous: FloatArray? = null
    var faceDown = false
        private set

    /** Returns an edge only after a sustained posture, never a repeated event. */
    fun sample(timeNanos: Long, x: Float, y: Float, z: Float): Boolean? {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) {
            candidateSince = null; previous = null; lastTime = null
            return null
        }
        val last = lastTime
        if (last != null && timeNanos <= last) return null
        if (last == null || timeNanos - last > 500_000_000L) {
            candidateSince = null
            previous = null
        }
        lastTime = timeNanos
        val prior = previous
        previous = floatArrayOf(x, y, z)
        val magnitude = sqrt(x*x + y*y + z*z)
        val delta = prior?.let { sqrt((x-it[0])*(x-it[0]) + (y-it[1])*(y-it[1]) + (z-it[2])*(z-it[2])) }
        val stable = magnitude in 8.0f..11.6f && delta != null && delta < 1.3f
        val cosine = if (magnitude > 0f) -z / magnitude else 0f
        val candidate = if (faceDown) stable && cosine < 0.65f else stable && cosine >= 0.94f
        if (!candidate) { candidateSince = null; return null }
        val start = candidateSince ?: timeNanos.also { candidateSince = it }
        val dwell = if (faceDown) 350_000_000L else 700_000_000L
        if (timeNanos - start < dwell) return null
        faceDown = !faceDown
        candidateSince = null
        return faceDown
    }

    fun reset() {
        candidateSince = null; lastTime = null; previous = null; faceDown = false
    }
}
