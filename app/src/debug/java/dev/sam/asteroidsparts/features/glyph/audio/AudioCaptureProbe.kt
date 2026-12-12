package dev.sam.asteroidsparts.features.glyph.audio

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** Debug-only boundary. Implementations reduce borrowed buffers before returning from callbacks. */
internal interface AudioCaptureSession : AutoCloseable {
    fun start(rateHz: Int, listener: AudioCaptureListener): AudioCaptureFormat
    override fun close()
}

internal interface AudioCaptureListener {
    fun onWaveform(rms: Double, samplingRateMilliHz: Int)
    fun onFft(peakMagnitude: Double, samplingRateMilliHz: Int)
    fun onFailure(message: String)
}

internal data class AudioCaptureFormat(
    val captureSize: Int,
    val captureRateMilliHz: Int,
    val samplingRateMilliHz: Int,
)

internal class AudioCaptureException(message: String) : RuntimeException(message)

/** Only scalar diagnostics survive a callback. No raw buffers, recordings or Glyph output. */
internal object AudioCaptureMetrics {
    fun waveformRms(waveform: ByteArray): Double {
        require(waveform.isNotEmpty())
        var squares = 0.0
        for (sample in waveform) {
            val centered = ((sample.toInt() and 0xff) - 128) / 128.0
            squares += centered * centered
        }
        return sqrt(squares / waveform.size)
    }

    /** Packed signed FFT: byte 0 = DC, byte 1 = Nyquist, then real/imaginary pairs.
     * Return the largest bin's magnitude in byte units, not calibrated dB or signal RMS.
     */
    fun fftPeakMagnitude(fft: ByteArray): Double {
        require(fft.size >= 2 && fft.size % 2 == 0)
        var peak = maxOf(abs(fft[0].toInt()), abs(fft[1].toInt())).toDouble()
        for (index in 2 until fft.size step 2) {
            peak = maxOf(peak, hypot(fft[index].toDouble(), fft[index + 1].toDouble()))
        }
        return peak
    }
}

internal enum class AudioProbeStatus {
    STOPPED, PERMISSION_REQUIRED, BLOCKED, WAITING_FOR_MUSIC, STARTING, CAPTURING, ERROR, CLOSED
}

internal data class AudioProbeEnvironment(
    val foreground: Boolean = false,
    val permissionGranted: Boolean = false,
    val policyAllowed: Boolean = false,
    val musicActive: Boolean = false,
)

internal data class AudioProbeSnapshot(
    val status: AudioProbeStatus = AudioProbeStatus.STOPPED,
    val message: String = "Stopped",
    val requestedRateHz: Int = 10,
    val musicActive: Boolean = false,
    val format: AudioCaptureFormat? = null,
    val rms: Double = 0.0,
    val fftPeak: Double = 0.0,
    val waveformSamplingRateMilliHz: Int = 0,
    val fftSamplingRateMilliHz: Int = 0,
    val waveformCallbacks: Long = 0,
    val fftCallbacks: Long = 0,
)

/** Main-thread confined, Android-independent opt-in lifecycle. There is no automatic retry
 * after an error, permission loss or leaving the Activity. Pause in the player releases
 * the native effect; playback resuming may reopen it while this probe remains requested.
 */
internal class AudioCaptureProbe(
    private val createSession: () -> AudioCaptureSession,
    private val onChanged: (AudioProbeSnapshot) -> Unit,
) : AutoCloseable {
    var snapshot = AudioProbeSnapshot()
        private set
    var requested = false
        private set
    private var environment = AudioProbeEnvironment()
    private var session: AudioCaptureSession? = null
    private var generation = 0L
    private var closed = false

    fun start(rateHz: Int = 10) {
        if (closed || requested) return
        require(rateHz in 1..30)
        requested = true
        snapshot = AudioProbeSnapshot(requestedRateHz = rateHz, musicActive = environment.musicActive)
        reconcile()
    }

    fun updateEnvironment(value: AudioProbeEnvironment) {
        if (closed) return
        environment = value
        if (!value.foreground && requested) {
            snapshot = snapshot.copy(musicActive = value.musicActive)
            stop()
            return
        }
        reconcile()
    }

    fun permissionDenied() {
        if (closed) return
        requested = false
        finish(AudioProbeStatus.PERMISSION_REQUIRED, "RECORD_AUDIO permission denied; tap Start to request access")
    }

    fun stop() {
        if (closed) return
        requested = false
        finish(AudioProbeStatus.STOPPED, "Stopped; capture released")
    }

    fun fail(message: String) {
        if (closed) return
        requested = false
        finish(AudioProbeStatus.ERROR, message)
    }

    private fun reconcile() {
        snapshot = snapshot.copy(musicActive = environment.musicActive)
        when {
            !requested -> publish(snapshot)
            !environment.foreground -> stop()
            !environment.permissionGranted -> permissionDenied()
            !environment.policyAllowed -> finish(AudioProbeStatus.BLOCKED, "Blocked by Glyph master/settings/Battery Saver policy")
            !environment.musicActive -> finish(AudioProbeStatus.WAITING_FOR_MUSIC, "Waiting for music; native capture released")
            session == null -> openSession()
            else -> publish(snapshot)
        }
    }

    private fun openSession() {
        val token = ++generation
        publish(snapshot.copy(status = AudioProbeStatus.STARTING, message = "Initializing Visualizer(0)"))
        try {
            val opened = createSession()
            session = opened
            val listener = object : AudioCaptureListener {
                private fun current() = generation == token && session === opened && requested

                override fun onWaveform(rms: Double, samplingRateMilliHz: Int) {
                    if (!current()) return
                    if (!rms.isFinite() || rms !in 0.0..1.0 || samplingRateMilliHz <= 0) {
                        fail("Invalid waveform metric or sampling frequency")
                        return
                    }
                    publish(snapshot.copy(rms = rms, waveformSamplingRateMilliHz = samplingRateMilliHz,
                        waveformCallbacks = snapshot.waveformCallbacks + 1))
                }

                override fun onFft(peakMagnitude: Double, samplingRateMilliHz: Int) {
                    if (!current()) return
                    if (!peakMagnitude.isFinite() || peakMagnitude !in 0.0..hypot(128.0, 128.0) || samplingRateMilliHz <= 0) {
                        fail("Invalid FFT metric or sampling frequency")
                        return
                    }
                    publish(snapshot.copy(fftPeak = peakMagnitude, fftSamplingRateMilliHz = samplingRateMilliHz,
                        fftCallbacks = snapshot.fftCallbacks + 1))
                }

                override fun onFailure(message: String) { if (current()) fail(message) }
            }
            val format = opened.start(snapshot.requestedRateHz, listener)
            // A synchronous failure callback may already have closed this session.
            if (generation == token && session === opened) {
                publish(snapshot.copy(status = AudioProbeStatus.CAPTURING,
                    message = "Capturing internal output mix", format = format))
            }
        } catch (_: SecurityException) {
            requested = false
            finish(AudioProbeStatus.PERMISSION_REQUIRED, "Audio capture permission unavailable or revoked")
        } catch (error: RuntimeException) {
            fail(if (error is AudioCaptureException) error.message ?: "Visualizer failure"
                else "Visualizer initialization failed (${error.javaClass.simpleName})")
        }
    }

    private fun finish(status: AudioProbeStatus, message: String) {
        // Invalidate callbacks before invoking native cleanup, including failed initialization.
        ++generation
        val previous = session
        session = null
        var cleanupFailure: RuntimeException? = null
        try { previous?.close() } catch (error: RuntimeException) { cleanupFailure = error }
        if (cleanupFailure != null) requested = false
        publish(snapshot.copy(status = if (cleanupFailure == null) status else AudioProbeStatus.ERROR,
            message = if (cleanupFailure == null) message else "$message; cleanup failed (${cleanupFailure.javaClass.simpleName})",
            rms = 0.0, fftPeak = 0.0))
    }

    private fun publish(value: AudioProbeSnapshot) {
        snapshot = value
        onChanged(value)
    }

    override fun close() {
        if (closed) return
        requested = false
        finish(AudioProbeStatus.CLOSED, "Diagnostics closed; capture released")
        closed = true
    }
}
