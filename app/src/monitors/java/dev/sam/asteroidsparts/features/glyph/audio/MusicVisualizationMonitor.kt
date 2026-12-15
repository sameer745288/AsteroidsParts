package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationEngine
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicRenderClock

internal data class MusicMonitorEnvironment(
    val enabled: Boolean = false,
    val policyAllowed: Boolean = false,
    val permissionGranted: Boolean = false,
    val musicActive: Boolean = false,
    val presentationAvailable: Boolean = false,
    val presentationEpoch: Long = 0,
)

/** Debug-only, main-thread confined coordination. The validated probe owns analysis,
 * native capture and callback generations. No hardware/session owner is created here.
 * Preemption releases capture and resets envelopes; restoration requires fresh samples.
 */
internal class MusicVisualizationMonitor(
    createSession: () -> AudioCaptureSession,
    private val publishFrame: (GlyphFrame?) -> Unit,
    private val nowMillis: () -> Long,
    private val onChanged: () -> Unit = {},
    private val onLiveState: (MusicLiveSnapshot) -> Unit = {},
    private val inactivityMs: Long = 2000,
) : AutoCloseable {
    private val engine = MusicVisualizationEngine()
    val renderClock = MusicRenderClock()
    private var lastSoundAt: Long? = null
    private var liveEpoch = 0L
    private var liveFrame = GlyphFrame.Off
    var releaseReason = "stopped"
        private set
    var validAnalysisUpdates = 0L
        private set
    var uniqueFrames = 0L
        private set
    private var environment = MusicMonitorEnvironment()
    private var closed = false
    private var previous: GlyphFrame? = null
    private var retryAt: Long? = null
    private var retries = 0
    private var lastWaveformAt = 0L
    private var lastFftAt = 0L
    private var captureStartedAt = 0L
    private val probe = AudioCaptureProbe(createSession, ::onSnapshot, nowMillis)
    var running = false
        private set
    var snapshot = AudioProbeSnapshot()
        private set
    var renderedFrames = 0L
        private set
    var submittedFrames = 0L
        private set
    var duplicateFrames = 0L
        private set
    var captureStarts = 0L
        private set
    var waveformCallbacks = 0L
        private set
    var fftCallbacks = 0L
        private set

    fun start() {
        if (closed || running) return
        running = true
        retries = 0
        retryAt = null
        clear()
        probe.updateEnvironment(probeEnvironment())
        probe.start(CAPTURE_HZ)
    }

    fun update(value: MusicMonitorEnvironment, mode: MusicVisualizationMode,
        style: MusicAnimationStyle = MusicAnimationStyle.BRIGHTNESS_PULSE) {
        if (closed) return
        if (mode != engine.mode || style != engine.style) {
            clear(reason = "visualization_changed", keepOutput = eligible() && value.enabled && value.policyAllowed &&
                value.permissionGranted && value.musicActive && value.presentationAvailable)
            engine.configure(mode, style, nowMillis())
        }
        val preemptedBetweenUpdates = value.presentationEpoch != environment.presentationEpoch
        environment = value
        if (preemptedBetweenUpdates) {
            clear()
            if (running) {
                probe.stop()
                retryAt = null
                retries = 0
            }
        }
        if (!eligible()) clear()
        probe.updateEnvironment(probeEnvironment())
        if (preemptedBetweenUpdates && running) probe.start(CAPTURE_HZ)
        publishLive()
        onChanged()
    }

    /** Route replacement invalidates samples and native configuration before reopening. */
    fun routeChanged() {
        if (!running || closed) return
        clear()
        probe.stop()
        retries = 0
        retryAt = null
        probe.start(CAPTURE_HZ)
    }

    fun stop() {
        if (closed) return
        running = false
        retryAt = null
        probe.stop()
        clear("stopped")
        publishLive()
        onChanged()
    }

    /** Called by the host at most 30 times/sec, and only while interpolation/retry needs it. */
    fun tick() {
        if (closed || !running) return
        val now = nowMillis()
        retryAt?.let { deadline ->
            if (now >= deadline && eligible()) {
                retryAt = null
                probe.start(CAPTURE_HZ)
            }
        }
        if (!eligible() || snapshot.status != AudioProbeStatus.CAPTURING) return
        val retain = lastSoundAt?.let { now - it < inactivityMs } == true
        // One final off render is required even if a callback has already expired the envelope.
        val animating = engine.needsRendering(now) || !liveFrame.isOff()
        if (animating || previous == null && retain) {
            val frame = engine.render(now)
            renderClock.rendered(now)
            renderedFrames++
            if (frame !== liveFrame) uniqueFrames++
            liveFrame = frame
            if (frame === previous) duplicateFrames++
            else if (retain || !frame.isOff()) {
                previous = frame
                submittedFrames++
                publishFrame(frame)
            }
            publishLive()
        }
        if (!retain && liveFrame.isOff() && previous != null) {
            previous = null
            releaseReason = "sustained_inactivity"
            publishFrame(null)
        }
    }

    fun nextTickDelayMs(): Long? = nextDelay(includeInactivityDeadline = false)

    fun nextWakeDelayMs(): Long? = nextDelay(includeInactivityDeadline = true)

    private fun nextDelay(includeInactivityDeadline: Boolean): Long? {
        if (!running || closed) return null
        val now = nowMillis()
        if (eligible() && snapshot.status == AudioProbeStatus.CAPTURING) {
            val retain = lastSoundAt?.let { now - it < inactivityMs } == true
            if (engine.needsRendering(now) || !liveFrame.isOff() || previous == null && retain)
                return (renderClock.deadline(now) - now).coerceAtLeast(1)
            renderClock.idle()
            if (includeInactivityDeadline && previous != null && retain) return (checkNotNull(lastSoundAt) + inactivityMs - now).coerceAtLeast(1)
            if (includeInactivityDeadline && previous != null) return 1
        }
        return retryAt?.takeIf { eligible() }?.let { (it - now).coerceAtLeast(1) }
    }

    /** No idle polling. Host runs this only during capture. Never treats last RMS as a whole interval. */
    fun checkHealth() {
        if (!running || snapshot.status != AudioProbeStatus.CAPTURING) return
        val now = nowMillis()
        if (now - lastWaveformAt >= 5000 || now - lastFftAt >= 5000) {
            probe.fail("Audio callbacks stalled; capture released")
        } else if (now - captureStartedAt >= 5000) retries = 0
    }

    private fun onSnapshot(value: AudioProbeSnapshot) {
        val now = nowMillis()
        val began = value.status == AudioProbeStatus.CAPTURING && snapshot.status != value.status
        if (began) {
            captureStarts++
            captureStartedAt = now
            lastWaveformAt = now
            lastFftAt = now
        }
        if (value.waveformCallbacks > snapshot.waveformCallbacks) {
            waveformCallbacks += value.waveformCallbacks - snapshot.waveformCallbacks
            lastWaveformAt = now
        }
        if (value.fftCallbacks > snapshot.fftCallbacks) {
            fftCallbacks += value.fftCallbacks - snapshot.fftCallbacks
            lastFftAt = now
        }
        if (value.status == AudioProbeStatus.CAPTURING && eligible()) {
            // Receive every analysis result synchronously, before host/UI flow conflation.
            if (value.analysis !== snapshot.analysis) {
                if (value.analysis.validInput) {
                    validAnalysisUpdates++
                    if (!value.analysis.silent && value.analysis.normalizedAmplitude > 0) lastSoundAt = now
                }
                engine.offer(value.analysis, now)
            }
        } else clear()
        if (value.status == AudioProbeStatus.ERROR && snapshot.status != AudioProbeStatus.ERROR &&
            running && retries < RETRY_MS.size) {
            retryAt = now + RETRY_MS[retries++]
        }
        snapshot = value
        publishLive()
        onChanged()
    }

    private fun eligible() = running && environment.enabled && environment.policyAllowed &&
        environment.permissionGranted && environment.musicActive && environment.presentationAvailable

    private fun probeEnvironment() = AudioProbeEnvironment(
        foreground = running,
        permissionGranted = environment.permissionGranted,
        policyAllowed = environment.enabled && environment.policyAllowed && environment.presentationAvailable,
        musicActive = environment.musicActive,
    )

    private fun clear(reason: String = "capture_unavailable", keepOutput: Boolean = false) {
        engine.reset(nowMillis())
        renderClock.idle()
        if (!keepOutput) lastSoundAt = null
        if (keepOutput && !liveFrame.isOff()) uniqueFrames++
        liveFrame = GlyphFrame.Off
        liveEpoch++
        releaseReason = reason
        val old = previous
        if (old != null) {
            previous = if (keepOutput) GlyphFrame.Off else null
            if (!keepOutput || !old.isOff()) {
                if (keepOutput) submittedFrames++
                publishFrame(previous)
            }
        }
    }

    private fun publishLive() = onLiveState(MusicLiveSnapshot(
        capturing = running && eligible() && snapshot.status == AudioProbeStatus.CAPTURING,
        analysis = snapshot.analysis, frame = liveFrame, mode = engine.mode, style = engine.style, epoch = liveEpoch,
        monitorRunning = running,
    ))

    override fun close() {
        if (closed) return
        stop()
        closed = true
        probe.close()
    }

    companion object {
        const val CAPTURE_HZ = 20
        private val RETRY_MS = longArrayOf(250, 1000, 3000)
    }
}
