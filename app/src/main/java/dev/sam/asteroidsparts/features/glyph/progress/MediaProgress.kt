package dev.sam.asteroidsparts.features.glyph.progress

import kotlin.math.ceil
import kotlin.math.floor

/** Pure elapsed-time projection of a MediaSession playback anchor. */
internal data class MediaProgress(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
    val speed: Float,
    val playing: Boolean,
) {
    fun fraction(nowMs: Long): Float? {
        val projected = projectedPosition(nowMs) ?: return null
        return (projected / durationMs).toFloat().coerceIn(0f, 1f)
    }

    private fun projectedPosition(nowMs: Long): Double? {
        if (!playing || positionMs < 0 || durationMs <= 0 ||
            !speed.isFinite() || speed <= 0f) return null
        val elapsed = if (updatedAtMs > 0 && nowMs >= updatedAtMs) nowMs - updatedAtMs else 0L
        val projected = positionMs.toDouble() + elapsed.toDouble() * speed
        if (projected >= durationMs) return null
        return projected
    }

    /** Wake near the next whole-LED rounding boundary, or track completion.
     * Bound the interval for periodic reconciliation and avoid polling unknown anchors.
     */
    fun nextRefreshDelayMs(nowMs: Long, channels: Int): Long? {
        require(channels > 0)
        val position = projectedPosition(nowMs) ?: return null
        if (updatedAtMs <= 0) return null
        if (updatedAtMs > nowMs) return (updatedAtMs - nowMs).coerceIn(100L, 5_000L)
        val lit = floor(position / durationMs * channels + 0.5).toInt()
        val next = if (lit >= channels) durationMs.toDouble()
            else durationMs.toDouble() * (lit + 0.5) / channels
        return (ceil((next - position) / speed) + 1.0).coerceIn(100.0, 5_000.0).toLong()
    }
}
