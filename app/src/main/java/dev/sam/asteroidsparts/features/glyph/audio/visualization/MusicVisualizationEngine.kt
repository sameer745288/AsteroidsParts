package dev.sam.asteroidsparts.features.glyph.audio.visualization

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlin.math.roundToInt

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
 * Latest band targets are coalesced; accepted onset envelopes survive later non-beat updates.
 * Cumulative beat metadata also recovers a known last event if its flag was conflated.
 * Missing earlier event timestamps cannot be reconstructed and are never invented.
 * No hardware, brightness setting, audio capture, periodic beat clock or I/O lives here.
 */
internal class MusicVisualizationEngine(private val config: MusicVisualizationConfig = MusicVisualizationConfig()) {
    var mode = MusicVisualizationMode.BEAT_TRIGGER
        private set
    var observedBeatEvents = 0L
        private set
    private val starts = DoubleArray(BANDS)
    private val targets = DoubleArray(BANDS)
    private val startedAt = LongArray(BANDS)
    private val durations = LongArray(BANDS)
    private val renderedBands = DoubleArray(BANDS)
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
    private val pulseProfiles = Array(MAX_PULSES) { DoubleArray(BANDS) }
    private var nextPulse = 0

    fun setMode(value: MusicVisualizationMode, nowMs: Long) {
        if (value == mode) return
        reset(nowMs)
        mode = value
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
        for (band in 0 until BANDS) {
            val level = frame.bandLevel(band)
            val target = when (mode) {
                MusicVisualizationMode.BAND_INTENSITY -> activity * (0.10 + 0.90 * level)
                MusicVisualizationMode.INVERTED_BAND_INTENSITY -> activity * (0.10 + 0.90 * (1.0 - level))
                MusicVisualizationMode.BEAT_TRIGGER -> 0.0
            }
            retarget(band, target, nowMs)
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
                    for (band in 0 until BANDS) {
                        // Retain the demo's broad pulse with band-dependent spatial contrast.
                        pulseProfiles[nextPulse][band] = 0.13 + 0.87 * (0.45 + 0.55 * frame.bandLevel(band))
                    }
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
        renderedBands.fill(0.0)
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
                for (band in 0 until BANDS) renderedBands[band] = maxOf(renderedBands[band],
                    pulsePeaks[pulse] * shape * fade * pulseProfiles[pulse][band])
            }
        } else for (band in 0 until BANDS) renderedBands[band] = levelAt(band, nowMs)
        // Iterate the shared physical groups; keep the demo's frequency projection in driver order.
        for (strip in GlyphStrip.entries) for (channel in strip.channels) {
            channels[channel] = (renderedBands[GlyphGeneratedPatterns.audioBandForChannel(channel)]
                .coerceIn(0.0, 1.0) * Phone3aGlyphProfile.FRAME_MAX).roundToInt()
        }
        if (!channels.contentEquals(previousChannels)) {
            channels.copyInto(previousChannels)
            cachedFrame = if (channels.all { it == 0 }) GlyphFrame.Off else GlyphFrame.of(channels)
        }
        return cachedFrame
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
        for (band in 0 until BANDS) retarget(band, 0.0, nowMs)
        for (pulse in pulseTimes.indices) if (pulseTimes[pulse] >= 0 && pulseFadeAt[pulse] < 0) pulseFadeAt[pulse] = nowMs
    }

    private fun retarget(band: Int, target: Double, nowMs: Long) {
        if (target == targets[band]) return
        val current = levelAt(band, nowMs)
        starts[band] = current; targets[band] = target; startedAt[band] = nowMs
        durations[band] = if (target > current) config.attackMs else config.releaseMs
    }

    private fun levelAt(band: Int, nowMs: Long): Double {
        val duration = durations[band]
        if (duration == 0L || nowMs - startedAt[band] >= duration) return targets[band]
        return starts[band] + (targets[band] - starts[band]) * smooth((nowMs - startedAt[band]).toDouble() / duration)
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
        const val MAX_PULSES = 16
    }
}
