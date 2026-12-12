package dev.sam.asteroidsparts.features.glyph.audio

/** Reset on capture admission, so blocked/waiting time never enters rate denominators. */
internal class MusicRateWindow {
    private var beganAt: Long? = null
    private var baseline = LongArray(0)
    fun reset(nowMs: Long, counters: LongArray) { beganAt = nowMs; baseline = counters.copyOf() }
    fun clear() { beganAt = null }
    fun take(nowMs: Long, counters: LongArray, minimumMs: Long = 10000): Sample? {
        val began = beganAt ?: return null
        if (nowMs - began < minimumMs || counters.size != baseline.size) return null
        val result = Sample(nowMs - began, LongArray(counters.size) { (counters[it] - baseline[it]).coerceAtLeast(0) })
        reset(nowMs, counters)
        return result
    }
    data class Sample(val durationMs: Long, val deltas: LongArray) {
        fun rate(index: Int): Double = deltas[index] * 1000.0 / durationMs
    }
}
