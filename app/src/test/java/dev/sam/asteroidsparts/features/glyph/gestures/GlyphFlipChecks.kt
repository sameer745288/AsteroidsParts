package dev.sam.asteroidsparts.features.glyph.gestures

import dev.sam.asteroidsparts.features.glyph.data.FlipRingerMode

internal object GlyphFlipChecks {
    fun stablePostureAndHysteresis() {
        val detector = FlipDetector()
        var t = 0L
        fun samples(n: Int, x: Float, z: Float) = List(n) { detector.sample((t++ * 100_000_000L), x, 0f, z) }.filterNotNull()
        check(samples(10, 0f, 9.81f).isEmpty())
        check(samples(12, 0f, -9.81f) == listOf(true))
        check(samples(20, 0f, -9.81f).isEmpty())
        check(samples(12, 5.5f, -8.1f).isEmpty()) // still within exit hysteresis
        check(samples(12, 9.81f, 0f) == listOf(false))
        check(samples(20, 9.81f, 0f).isEmpty())
        check(samples(12, 0f, -9.81f) == listOf(true))
    }
    fun movementAndGaps() {
        val detector = FlipDetector()
        var t = 0L
        repeat(20) { check(detector.sample(t.also { t += 100_000_000L }, if (it % 2 == 0) 0f else 3f, 0f, -9.81f) == null) }
        repeat(5) { check(detector.sample(t.also { t += 100_000_000L }, 0f, 0f, -9.81f) == null) }
        t += 2_000_000_000L
        repeat(5) { check(detector.sample(t.also { t += 100_000_000L }, 0f, 0f, -9.81f) == null) }
        check(detector.sample(t, Float.NaN, 0f, -9.81f) == null)
        check(!detector.faceDown)
        detector.reset()
        check(!detector.faceDown)
    }
    fun ringerOwnership() {
        var mode = 2
        val lease = FlipRingerLease({ mode }, { mode = it })
        lease.enter(0); check(mode == 0)
        lease.release(); check(mode == 2)
        lease.enter(0); mode = 1
        lease.release(); check(mode == 1) // user override wins
        lease.enter(1); lease.release(); check(mode == 1)
        val ignored = FlipRingerLease({ mode }, {})
        ignored.enter(0); ignored.release(); check(mode == 1)
    }
    fun ringerDefaults() {
        check(FlipRingerMode.restore(null) == FlipRingerMode.FOLLOW_SYSTEM)
        check(FlipRingerMode.restore("invalid") == FlipRingerMode.FOLLOW_SYSTEM)
        for (mode in FlipRingerMode.entries) check(FlipRingerMode.restore(mode.name) == mode)
    }
}
