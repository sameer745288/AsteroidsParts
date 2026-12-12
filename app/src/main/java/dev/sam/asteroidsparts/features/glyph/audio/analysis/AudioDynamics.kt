package dev.sam.asteroidsparts.features.glyph.audio.analysis

import kotlin.math.exp

/** Tuning is expressed in milliseconds and relative digital amplitude, never callback counts. */
internal data class AudioAnalysisConfig(
    val attackMs: Double = 40.0,
    val releaseMs: Double = 350.0,
    val noiseFloor: Double = 0.008,
    val silenceOpenAmplitude: Double = 0.012,
    val silenceCloseAmplitude: Double = 0.008,
    val silenceHoldMs: Long = 250,
    // Sub-threshold audio must also have stable, concentrated FFT energy before admission.
    val quietSignalAmplitude: Double = 0.009,
    val quietSpectrumConfirmationMs: Long = 150,
    val quietSpectrumConcentration: Double = 0.6,
    val quietSpectrumMinimumPower: Double = 2.0 / (128.0 * 128.0),
    val targetAmplitude: Double = 0.65,
    val maximumGain: Double = 8.0,
    val gainDecreaseMs: Double = 100.0,
    val gainIncreaseMs: Double = 1500.0,
    val gainHoldMs: Long = 1000,
    val silenceGainReleaseMs: Double = 3000.0,
    val loudnessAttackMs: Double = 100.0,
    val loudnessReleaseMs: Double = 2000.0,
    val minimumBeatIntervalMs: Long = 250,
    val onsetBaselineMs: Double = 1200.0,
    val onsetFluxFloor: Double = 0.12,
    val resetGapMs: Long = 2000,
    // These are callback-delivery times, not hardware sample timestamps. Accept a fresh
    // waveform only once and within a fraction of the fastest supported capture interval.
    val maximumWaveformAgeMs: Long = 25,
) {
    init {
        require(listOf(attackMs, releaseMs, gainDecreaseMs, gainIncreaseMs, loudnessAttackMs,
            loudnessReleaseMs, onsetBaselineMs, silenceGainReleaseMs).all { it.isFinite() && it > 0 })
        require(noiseFloor.isFinite() && noiseFloor in 0.0..0.5)
        require(silenceCloseAmplitude.isFinite() && silenceCloseAmplitude >= noiseFloor)
        require(silenceOpenAmplitude.isFinite() && silenceOpenAmplitude > silenceCloseAmplitude && silenceOpenAmplitude <= 1)
        require(quietSignalAmplitude.isFinite() && quietSignalAmplitude > silenceCloseAmplitude && quietSignalAmplitude < silenceOpenAmplitude)
        require(quietSpectrumConcentration.isFinite() && quietSpectrumConcentration in 0.0..1.0)
        require(quietSpectrumMinimumPower.isFinite() && quietSpectrumMinimumPower > 0)
        require(targetAmplitude.isFinite() && targetAmplitude in 0.01..1.0)
        require(maximumGain.isFinite() && maximumGain in 1.0..32.0)
        require(onsetFluxFloor.isFinite() && onsetFluxFloor in 0.01..1.0)
        require(silenceHoldMs >= 0 && quietSpectrumConfirmationMs > 0 && gainHoldMs >= 0 &&
            minimumBeatIntervalMs >= 0 && resetGapMs > 0 && maximumWaveformAgeMs > 0)
    }
}

/** Exact exponential step response for a held target: alpha = 1 - exp(-dt / tau).
 * First observation seeds the value; subsequent changes obey independent attack/release.
 */
internal class AudioTimeSmoother(private val attackMs: Double, private val releaseMs: Double) {
    var value = 0.0
        private set
    private var lastTimeMs: Long? = null

    init { require(attackMs.isFinite() && attackMs > 0 && releaseMs.isFinite() && releaseMs > 0) }

    fun update(target: Double, nowMs: Long, timeConstantMs: Double? = null): Double {
        require(target.isFinite() && nowMs >= 0)
        require(timeConstantMs == null || timeConstantMs.isFinite() && timeConstantMs > 0)
        val previous = lastTimeMs
        require(previous == null || nowMs >= previous)
        if (previous == null) value = target
        else {
            val tau = timeConstantMs ?: if (target > value) attackMs else releaseMs
            value += (target - value) * (1.0 - exp(-(nowMs - previous).toDouble() / tau))
        }
        lastTimeMs = nowMs
        return value
    }

    fun reset() { value = 0.0; lastTimeMs = null }
}

internal class AudioAmplitudeNormalizer(private val config: AudioAnalysisConfig) {
    private val loudness = AudioTimeSmoother(config.loudnessAttackMs, config.loudnessReleaseMs)
    // A lower target gain must respond faster than an increase in gain.
    private val gainFilter = AudioTimeSmoother(config.gainIncreaseMs, config.gainDecreaseMs)
    private var quietSinceMs: Long? = null
    private var lastSignalMs: Long? = null
    private var gainUpdatedAtMs: Long? = null
    var signalPresent = false
        private set
    var gain = 1.0
        private set
    var amplitude = 0.0
        private set
    var silent = true
        private set

    fun update(rms: Double, nowMs: Long, quietSpectrumConfirmed: Boolean = false) {
        require(rms.isFinite() && rms in 0.0..1.0)
        signalPresent = rms >= config.silenceOpenAmplitude ||
            quietSpectrumConfirmed && rms >= config.quietSignalAmplitude
        when {
            signalPresent -> { silent = false; quietSinceMs = null; lastSignalMs = nowMs }
            rms <= config.silenceCloseAmplitude || !quietSpectrumConfirmed -> {
                val since = quietSinceMs ?: nowMs.also { quietSinceMs = it }
                if (nowMs - since >= config.silenceHoldMs) silent = true
            }
            else -> quietSinceMs = null // Hysteresis preserves state, not an interrupted quiet interval.
        }
        // Freeze learned loudness through gaps: zero/noise must not train gain upward.
        val envelope = loudness.update(if (signalPresent) rms else loudness.value, nowMs)
        val holdGain = lastSignalMs?.let { nowMs - it <= config.gainHoldMs } == true
        val target = when {
            signalPresent -> (config.targetAmplitude / maxOf(envelope, config.quietSignalAmplitude)).coerceIn(0.5, config.maximumGain)
            holdGain -> gain
            else -> 1.0
        }
        if (!initialized) { gainFilter.update(1.0, nowMs); initialized = true }
        val holdDeadline = lastSignalMs?.plus(config.gainHoldMs)
        if (!signalPresent && holdDeadline != null && nowMs > holdDeadline &&
            gainUpdatedAtMs?.let { it < holdDeadline } == true) {
            // Split at the hold boundary instead of charging a whole callback interval
            // to gain decay. This also handles a delayed first quiet observation.
            gainFilter.update(gain, holdDeadline, config.silenceGainReleaseMs)
        }
        gain = gainFilter.update(target, nowMs, if (signalPresent) null else config.silenceGainReleaseMs)
            .coerceIn(0.5, config.maximumGain)
        gainUpdatedAtMs = nowMs
        amplitude = if (!signalPresent) 0.0 else ((rms - config.noiseFloor).coerceAtLeast(0.0) * gain).coerceIn(0.0, 1.0)
    }

    private var initialized = false

    fun reset() {
        loudness.reset(); gainFilter.reset(); quietSinceMs = null; lastSignalMs = null; gainUpdatedAtMs = null
        gain = 1.0; amplitude = 0.0; silent = true; signalPresent = false; initialized = false
    }
}
