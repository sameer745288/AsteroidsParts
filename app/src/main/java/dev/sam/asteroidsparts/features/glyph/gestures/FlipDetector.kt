package dev.sam.asteroidsparts.features.glyph.gestures

import kotlin.math.sqrt

/** Timestamp-based posture hysteresis; no Android dependencies. Acceleration is in m/s². */
internal class FlipDetector {
    private var candidateSince: Long? = null
    private var lastTime: Long? = null
    private var hasPrevious = false
    private var previousX = 0f
    private var previousY = 0f
    private var previousZ = 0f
    var faceDown = false
        private set

    /** Returns an edge only after a sustained posture, never a repeated event. */
    fun sample(timeNanos: Long, x: Float, y: Float, z: Float): Boolean? {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) {
            candidateSince = null; hasPrevious = false; lastTime = null
            return null
        }
        val last = lastTime
        if (last != null && timeNanos <= last) return null
        if (last == null || timeNanos - last > 500_000_000L) {
            candidateSince = null
            hasPrevious = false
        }
        lastTime = timeNanos
        val magnitude = sqrt(x*x + y*y + z*z)
        val dx = x - previousX
        val dy = y - previousY
        val dz = z - previousZ
        val stable = hasPrevious && magnitude in 8.0f..11.6f &&
            sqrt(dx*dx + dy*dy + dz*dz) < 1.3f
        previousX = x; previousY = y; previousZ = z
        hasPrevious = true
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
        candidateSince = null; lastTime = null; hasPrevious = false; faceDown = false
    }
}
