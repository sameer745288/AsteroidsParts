package dev.sam.asteroidsparts.features.glyph.audio.visualization

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal enum class MusicVisualizationMode(val label: String) {
    BEAT_TRIGGER("Beat trigger"),
    BAND_INTENSITY("Band intensity"),
    INVERTED_BAND_INTENSITY("Band intensity (inverted)")
}

/** Visual interpolation only; Phase 9C signal processing and gain are unchanged.
 * Durations are milliseconds. The timeout exceeds two 5 Hz update intervals.
 */
internal data class MusicVisualizationConfig(
    val attackMs: Long = 60,
    val releaseMs: Long = 180,
    val pulseAttackMs: Long = 30,
    val pulseDecayMs: Long = 350,
    val staleAfterMs: Long = 450,
) {
    init {
        require(attackMs in 1..5000 && releaseMs in 1..5000)
        require(pulseAttackMs in 1..5000 && pulseDecayMs in 1..5000)
        require(staleAfterMs in 201..5000)
    }
}

/** Single-owner, Android-free frame generator. Offer EVERY processed result before any UI/
 * StateFlow conflation. Rendering may then run independently at any monotonic cadence.
 * Latest strip-length targets are coalesced; accepted onset envelopes survive later non-beat updates.
 * Cumulative beat metadata also recovers a known last event if its flag was conflated.
 * Missing earlier event timestamps cannot be reconstructed and are never invented.
 * Bass/mid/treble control upper-left/right/lower-left respectively. Style projects
 * the SAME smoothed level to either uniform strip brightness or contiguous length.
 * Fill uses raw 4095 with one eased fractional boundary and exact zeros beyond it.
 * Beat pulses share one envelope, projected as brightness or synchronized length. No hardware, brightness setting,
 * audio capture, periodic beat clock or I/O lives here.
 */
internal class MusicVisualizationEngine(private val config: MusicVisualizationConfig = MusicVisualizationConfig()) {
    var mode = MusicVisualizationMode.BEAT_TRIGGER
        private set
    var style = MusicAnimationStyle.BRIGHTNESS_PULSE
        private set
    var observedBeatEvents = 0L
        private set
    private val starts = DoubleArray(STRIPS)
    private val targets = DoubleArray(STRIPS)
    private val startedAt = LongArray(STRIPS)
    private val durations = LongArray(STRIPS)
    private val channels = IntArray(Phone3aGlyphProfile.CHANNEL_COUNT)
    private val previousChannels = IntArray(Phone3aGlyphProfile.CHANNEL_COUNT)
    private var cachedFrame = GlyphFrame.Off
    private var lastNow = 0L
    private var acceptNotBefore = 0L
    private var lastInput: Long? = null
    private var expired = false
    private var beatCount: Long? = null
    private var lastBeatTime: Long? = null
    private var lastAnalysis: AudioAnalysisFrame? = null
    // Fixed ring: enough for overlapping real onsets; no backlog is replayed later.
    private val pulseTimes = LongArray(MAX_PULSES) { -1L }
    private val pulsePeaks = DoubleArray(MAX_PULSES)
    private val pulseFadeAt = LongArray(MAX_PULSES) { -1L }
    private var nextPulse = 0

    fun setMode(value: MusicVisualizationMode, nowMs: Long) = configure(value, style, nowMs)

    fun setStyle(value: MusicAnimationStyle, nowMs: Long) = configure(mode, value, nowMs)

    fun configure(mode: MusicVisualizationMode, style: MusicAnimationStyle, nowMs: Long) {
        if (mode == this.mode && style == this.style) return
        reset(nowMs)
        this.mode = mode
        this.style = style
    }

    /** Returns false for invalid/stale data. Invalid data fades out; poisoned values or
     * clock reversal clear immediately. No input array or mutable frame backing is retained.
     */
    fun offer(frame: AudioAnalysisFrame, nowMs: Long): Boolean {
        if (!advanceClock(nowMs)) return false
        if (frame === lastAnalysis) return true
        val sampledAt = frame.fftTimestampMs ?: nowMs
        if (sampledAt < 0 || sampledAt > nowMs) { reset(nowMs); return false }
        if (sampledAt < acceptNotBefore) return false
        if (!frame.validInput || nowMs - sampledAt > config.staleAfterMs) {
            fadeOut(nowMs)
            return false
        }
        if (!valid(frame)) { reset(nowMs); return false }
        if (lastInput?.let { sampledAt < it } == true || beatCount?.let { frame.beatCount < it } == true) {
            reset(nowMs) // Analysis restarted: clear old pulses and intensity before reseeding.
        }
        lastAnalysis = frame
        lastInput = sampledAt
        expired = false
        val activity = if (frame.silent || frame.normalizedAmplitude <= 0) 0.0 else frame.smoothedIntensity
        // Exact Phase 9C regional powers preserve 250/4000 Hz boundaries; no re-binning
        // or modification of the 15 processed UI bands. A square-root share expresses
        // relative spectral amplitude; the existing global activity controls fill length.
        // Scale before summing to stay finite even for malformed extreme finite powers.
        val maximumPower = maxOf(frame.bassEnergy, frame.midrangeEnergy, frame.trebleEnergy)
        val relativeTotal = if (maximumPower > 0)
            frame.bassEnergy / maximumPower + frame.midrangeEnergy / maximumPower + frame.trebleEnergy / maximumPower else 0.0
        for (strip in GlyphStrip.entries) {
            val power = when (strip) {
                GlyphStrip.UPPER_LEFT -> frame.bassEnergy
                GlyphStrip.RIGHT -> frame.midrangeEnergy
                GlyphStrip.LOWER_LEFT -> frame.trebleEnergy
            }
            val spectralAmplitude = if (relativeTotal > 0) sqrt((power / maximumPower / relativeTotal).coerceIn(0.0, 1.0)) else 0.0
            val target = if (relativeTotal == 0.0) 0.0 else when (mode) {
                MusicVisualizationMode.BAND_INTENSITY -> activity * spectralAmplitude
                MusicVisualizationMode.INVERTED_BAND_INTENSITY -> activity * (1.0 - spectralAmplitude)
                MusicVisualizationMode.BEAT_TRIGGER -> 0.0
            }
            retarget(strip.ordinal, target, nowMs)
        }
        val previousCount = beatCount
        val eventTime = frame.lastBeatTimeMs
        val newEvents = when {
            previousCount != null -> frame.beatCount - previousCount
            frame.beatDetected && eventTime == sampledAt -> 1L
            else -> 0L // First retained snapshot primes history, without replaying old beats.
        }
        if (newEvents > 0) {
            observedBeatEvents += newEvents
            if (eventTime != null && eventTime != lastBeatTime && eventTime >= acceptNotBefore &&
                eventTime <= sampledAt && nowMs - eventTime <= config.staleAfterMs) {
                val energy = maxOf(frame.normalizedAmplitude, frame.smoothedIntensity)
                if (mode == MusicVisualizationMode.BEAT_TRIGGER && energy > 0) {
                    pulseTimes[nextPulse] = eventTime
                    pulsePeaks[nextPulse] = energy
                    pulseFadeAt[nextPulse] = -1
                    nextPulse = (nextPulse + 1) % MAX_PULSES
                }
                lastBeatTime = eventTime
            }
        }
        beatCount = frame.beatCount
        return true
    }

    /** Full 12-bit pattern intensities. Global brightness belongs to the eventual transport. */
    fun render(nowMs: Long): GlyphFrame {
        if (!advanceClock(nowMs)) return GlyphFrame.Off
        var pulseIntensity = 0.0
        if (mode == MusicVisualizationMode.BEAT_TRIGGER) {
            for (pulse in pulseTimes.indices) {
                val time = pulseTimes[pulse]
                if (time < 0) continue
                val age = nowMs - time
                val fadeAt = pulseFadeAt[pulse]
                if (age >= config.pulseAttackMs + config.pulseDecayMs ||
                    fadeAt >= 0 && nowMs - fadeAt >= config.releaseMs) { pulseTimes[pulse] = -1; continue }
                val shape = if (age < config.pulseAttackMs) smooth(age.toDouble() / config.pulseAttackMs)
                    else 1 - smooth((age - config.pulseAttackMs).toDouble() / config.pulseDecayMs)
                val fade = if (fadeAt < 0) 1.0 else 1 - smooth((nowMs - fadeAt).toDouble() / config.releaseMs)
                // One shared envelope, no independently modulated neighbouring LEDs.
                pulseIntensity = maxOf(pulseIntensity, pulsePeaks[pulse] * shape * fade)
            }
            for (strip in GlyphStrip.entries) project(strip, pulseIntensity)
        } else for (strip in GlyphStrip.entries) project(strip, levelAt(strip.ordinal, nowMs))
        if (!channels.contentEquals(previousChannels)) {
            channels.copyInto(previousChannels)
            cachedFrame = if (channels.all { it == 0 }) GlyphFrame.Off else GlyphFrame.of(channels)
        }
        return cachedFrame
    }

    private fun project(strip: GlyphStrip, level: Double) {
        val bounded = level.coerceIn(0.0, 1.0)
        when (style) {
            MusicAnimationStyle.BRIGHTNESS_PULSE -> {
                val intensity = (bounded * Phone3aGlyphProfile.FRAME_MAX).roundToInt()
                for (channel in strip.channels) channels[channel] = intensity
            }
            MusicAnimationStyle.PROGRESS_FILL -> GlyphGeneratedPatterns.writeLevel(
                channels, strip, bounded.toFloat(), softEdge = true)
        }
    }

    /** Allows debug scheduling to stop completely once the output has settled off. */
    fun needsRendering(nowMs: Long): Boolean {
        if (!advanceClock(nowMs)) return false
        if (mode == MusicVisualizationMode.BEAT_TRIGGER) return pulseTimes.indices.any {
            pulseTimes[it] >= 0 && nowMs - pulseTimes[it] < config.pulseAttackMs + config.pulseDecayMs &&
                (pulseFadeAt[it] < 0 || nowMs - pulseFadeAt[it] < config.releaseMs)
        }
        return targets.indices.any { targets[it] > 0 || nowMs - startedAt[it] < durations[it] }
    }

    fun reset(nowMs: Long = 0) {
        starts.fill(0.0); targets.fill(0.0); durations.fill(0); startedAt.fill(nowMs.coerceAtLeast(0))
        pulseTimes.fill(-1); pulsePeaks.fill(0.0); pulseFadeAt.fill(-1); nextPulse = 0
        channels.fill(0); previousChannels.fill(0); cachedFrame = GlyphFrame.Off
        lastInput = null; expired = false; beatCount = null; lastBeatTime = null; lastAnalysis = null
        lastNow = nowMs.coerceAtLeast(0); acceptNotBefore = lastNow; observedBeatEvents = 0
    }

    private fun advanceClock(nowMs: Long): Boolean {
        if (nowMs < 0 || nowMs < lastNow) { reset(nowMs); return false }
        lastNow = nowMs
        val inputTime = lastInput
        if (!expired && inputTime != null && nowMs - inputTime >= config.staleAfterMs) {
            fadeOut(inputTime + config.staleAfterMs)
            expired = true
        }
        return true
    }

    private fun fadeOut(nowMs: Long) {
        for (strip in GlyphStrip.entries) retarget(strip.ordinal, 0.0, nowMs)
        for (pulse in pulseTimes.indices) if (pulseTimes[pulse] >= 0 && pulseFadeAt[pulse] < 0) pulseFadeAt[pulse] = nowMs
    }

    private fun retarget(stripIndex: Int, target: Double, nowMs: Long) {
        if (target == targets[stripIndex]) return
        val current = levelAt(stripIndex, nowMs)
        starts[stripIndex] = current; targets[stripIndex] = target; startedAt[stripIndex] = nowMs
        durations[stripIndex] = if (target > current) config.attackMs else config.releaseMs
    }

    private fun levelAt(stripIndex: Int, nowMs: Long): Double {
        val duration = durations[stripIndex]
        if (duration == 0L || nowMs - startedAt[stripIndex] >= duration) return targets[stripIndex]
        return starts[stripIndex] + (targets[stripIndex] - starts[stripIndex]) * smooth((nowMs - startedAt[stripIndex]).toDouble() / duration)
    }

    private fun valid(frame: AudioAnalysisFrame): Boolean {
        if (!unit(frame.rmsAmplitude) || !unit(frame.normalizedAmplitude) || !unit(frame.smoothedIntensity) ||
            !frame.normalizationGain.isFinite() || frame.normalizationGain < 0 || frame.beatCount < 0 ||
            !power(frame.bassEnergy) || !power(frame.midrangeEnergy) || !power(frame.trebleEnergy)) return false
        if (frame.lastBeatTimeMs?.let { it < 0 || it > (frame.fftTimestampMs ?: lastNow) } == true) return false
        return try { (0 until BANDS).all { unit(frame.bandLevel(it)) } }
        catch (_: IndexOutOfBoundsException) { false }
    }

    private fun unit(value: Double) = value.isFinite() && value in 0.0..1.0
    private fun power(value: Double) = value.isFinite() && value >= 0
    private fun smooth(value: Double): Double = value.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    private companion object {
        const val BANDS = GlyphGeneratedPatterns.AUDIO_BANDS
        val STRIPS = GlyphStrip.entries.size
        const val MAX_PULSES = 16
    }
}
