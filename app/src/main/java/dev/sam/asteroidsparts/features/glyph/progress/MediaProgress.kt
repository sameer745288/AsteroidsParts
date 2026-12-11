package dev.sam.asteroidsparts.features.glyph.progress

/** Pure elapsed-time projection of a MediaSession playback anchor. */
internal data class MediaProgress(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
    val speed: Float,
    val playing: Boolean,
) {
    fun fraction(nowMs: Long): Float? {
        if (!playing || positionMs < 0 || durationMs <= 0 ||
            !speed.isFinite() || speed <= 0f) return null
        val elapsed = if (updatedAtMs > 0 && nowMs >= updatedAtMs) nowMs - updatedAtMs else 0L
        val projected = positionMs.toDouble() + elapsed.toDouble() * speed
        if (projected >= durationMs) return null
        return (projected / durationMs).toFloat().coerceIn(0f, 1f)
    }
}
