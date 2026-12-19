package dev.sam.asteroidsparts.features.glyph.charging

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Test

class ShakeDetectorTest {
    private val step = 20_000_000L

    /** Counts detections for a 50 Hz signal on top of a resting, face-down phone. */
    private fun count(seconds: Float, detector: ShakeDetector = ShakeDetector(), x: (Float) -> Float): Int =
        (0 until (seconds * 50).toInt()).count { i -> detector.sample(i * step, x(i * 0.02f), 0f, -9.81f) }

    private fun sine(amplitude: Float, hertz: Float) = { t: Float -> amplitude * sin(2 * PI.toFloat() * hertz * t) }

    @Test fun deliberateShakeIsDetectedOnceThenMayRepeat() {
        check(count(0.9f, x = sine(18f, 4f)) == 1)
        check(count(4f, x = sine(18f, 4f)) in 2..3)
    }

    @Test fun restAndGentleMovementAreIgnored() {
        check(count(5f) { 0f } == 0)
        check(count(5f, x = sine(6f, 3f)) == 0)
    }

    @Test fun singleBumpIsNotAShake() {
        check(count(3f) { t -> if (t in 1f..1.1f) 25f else if (t in 1.1f..1.2f) -25f else 0f } == 0)
    }

    @Test fun turningThePhoneOverIsNotAShake() {
        val detector = ShakeDetector()
        check((0 until 150).none { i ->
            val angle = (i / 25f).coerceIn(0f, 1f) * PI.toFloat()
            detector.sample(i * step, 9.81f * sin(angle), 0f, 9.81f * kotlin.math.cos(angle))
        })
    }

    @Test fun invalidAndRepeatedSamplesAreIgnored() {
        val detector = ShakeDetector()
        check(!detector.sample(0, 0f, 0f, 9.81f))
        repeat(20) { i -> check(!detector.sample(step, if (i % 2 == 0) 30f else -30f, 0f, 9.81f)) }
        check(!detector.sample(2 * step, Float.NaN, 0f, 0f))
    }

    @Test fun batteryFractionRejectsInvalidReadings() {
        check(batteryFraction(71, 100) == 0.71f)
        check(batteryFraction(-1, 100) == null && batteryFraction(5, 0) == null && batteryFraction(101, 100) == null)
    }
}
