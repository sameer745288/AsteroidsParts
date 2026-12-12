package dev.sam.asteroidsparts.features.glyph.audio.analysis

/** Scalar summaries only. A last-frame RMS of zero says nothing about earlier samples
 * in the reporting interval; peak RMS and individual beat events are collected separately.
 */
internal data class AudioAnalysisSummary(
    val durationMs: Long,
    val waveformCount: Long,
    val validFrames: Long,
    val rejectedFrames: Long,
    val lastRms: Double,
    val peakRms: Double,
    val meanBassEnergy: Double,
    val meanMidrangeEnergy: Double,
    val meanTrebleEnergy: Double,
    val dominantPeakBand: Int,
    val beatEvents: Long,
    val minimumBeatRms: Double?,
    val maximumDeliverySkewMs: Long?,
    val lastGain: Double?,
    val lastSilent: Boolean?,
)

/** One owner, monotonic milliseconds. Every waveform and every FFT result is recorded once.
 * No timer, arrays of samples or event history. Shutdown can flush one final partial interval.
 */
internal class AudioAnalysisIntervals(private val intervalMs: Long = 2000) {
    private var startedAt = 0L
    private var waveformCount = 0L
    private var validFrames = 0L
    private var rejectedFrames = 0L
    private var lastRms = 0.0
    private var peakRms = 0.0
    private var bass = 0.0
    private var midrange = 0.0
    private var treble = 0.0
    private var dominantBand = -1
    private var dominantPower = 0.0
    private var beats = 0L
    private var minimumBeatRms: Double? = null
    private var maximumSkew: Long? = null
    private var lastGain: Double? = null
    private var lastSilent: Boolean? = null

    init { require(intervalMs > 0) }

    fun recordWaveform(rms: Double) {
        require(rms.isFinite() && rms in 0.0..1.0)
        waveformCount++
        lastRms = rms; peakRms = maxOf(peakRms, rms)
    }

    fun recordFrame(frame: AudioAnalysisFrame) {
        frame.deliverySkewMs?.takeIf { it >= 0 }?.let { maximumSkew = maxOf(maximumSkew ?: 0, it) }
        if (!frame.validInput) { rejectedFrames++; return }
        validFrames++
        lastGain = frame.normalizationGain; lastSilent = frame.silent
        bass += frame.bassEnergy; midrange += frame.midrangeEnergy; treble += frame.trebleEnergy
        if (frame.dominantBandEnergy > dominantPower) {
            dominantPower = frame.dominantBandEnergy; dominantBand = frame.dominantBandIndex
        }
        if (frame.beatDetected) {
            beats++
            minimumBeatRms = minOf(minimumBeatRms ?: frame.rmsAmplitude, frame.rmsAmplitude)
        }
    }

    fun take(nowMs: Long, flush: Boolean = false): AudioAnalysisSummary? {
        require(nowMs >= startedAt)
        if ((!flush && nowMs - startedAt < intervalMs) || waveformCount + validFrames + rejectedFrames == 0L) return null
        val count = validFrames.coerceAtLeast(1).toDouble()
        return AudioAnalysisSummary(nowMs - startedAt, waveformCount, validFrames, rejectedFrames,
            lastRms, peakRms, bass / count, midrange / count, treble / count,
            dominantBand, beats, minimumBeatRms, maximumSkew, lastGain, lastSilent).also { reset(nowMs) }
    }

    fun reset(nowMs: Long) {
        require(nowMs >= 0)
        startedAt = nowMs; waveformCount = 0; validFrames = 0; rejectedFrames = 0
        lastRms = 0.0; peakRms = 0.0; bass = 0.0; midrange = 0.0; treble = 0.0
        dominantBand = -1; dominantPower = 0.0; beats = 0; minimumBeatRms = null; maximumSkew = null
        lastGain = null; lastSilent = null
    }
}
