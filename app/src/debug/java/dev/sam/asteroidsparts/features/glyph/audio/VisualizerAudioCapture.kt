package dev.sam.asteroidsparts.features.glyph.audio

import android.media.audiofx.Visualizer
import android.os.Looper

/** Native output-mix probe only. No AudioRecord, microphone source, file or LED transport. */
internal class VisualizerAudioCapture : AudioCaptureSession {
    private var visualizer: Visualizer? = null
    private var closed = false

    override fun start(rateHz: Int, listener: AudioCaptureListener): AudioCaptureFormat {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Capture must be configured on the main looper" }
        check(!closed && visualizer == null)
        require(rateHz in 1..30)
        val effect = Visualizer(0)
        visualizer = effect // Retain before configuring so partial failures still release it.
        checkStatus("disable before configuration", effect.setEnabled(false))
        val sizes = Visualizer.getCaptureSizeRange()
        if (sizes.size != 2 || sizes[0] <= 0 || sizes[0] > sizes[1] ||
            sizes.any { it and (it - 1) != 0 } || sizes[0] > MAX_CAPTURE_SIZE) {
            throw AudioCaptureException("Unsupported Visualizer capture-size range")
        }
        val size = 512.coerceIn(sizes[0], minOf(sizes[1], MAX_CAPTURE_SIZE))
        val rate = minOf(rateHz * 1000, Visualizer.getMaxCaptureRate())
        if (rate <= 0) throw AudioCaptureException("Visualizer reports no supported capture rate")
        checkStatus("capture size", effect.setCaptureSize(size))
        checkStatus("as-played scaling", effect.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED))
        checkStatus("waveform/FFT listener", effect.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
            private fun valid(data: ByteArray, samplingRate: Int): Boolean {
                if (closed || visualizer !== effect) return false
                if (data.size != size || samplingRate <= 0) {
                    listener.onFailure("Invalid Visualizer callback size or sampling frequency")
                    return false
                }
                return true
            }

            override fun onWaveFormDataCapture(visualizer: Visualizer, waveform: ByteArray, samplingRate: Int) {
                if (valid(waveform, samplingRate)) {
                    listener.onWaveform(AudioCaptureMetrics.waveformRms(waveform), samplingRate)
                }
            }

            override fun onFftDataCapture(visualizer: Visualizer, fft: ByteArray, samplingRate: Int) {
                if (valid(fft, samplingRate)) {
                    listener.onFft(AudioCaptureMetrics.fftPeakMagnitude(fft), samplingRate)
                }
            }
        }, rate, true, true))
        checkStatus("enable", effect.setEnabled(true))
        val samplingRate = effect.samplingRate
        if (samplingRate <= 0) throw AudioCaptureException("Visualizer reports an invalid sampling frequency")
        return AudioCaptureFormat(size, rate, samplingRate)
    }

    override fun close() {
        if (closed) return
        closed = true
        val effect = visualizer ?: return
        visualizer = null
        var failure: RuntimeException? = null
        fun attempt(action: () -> Unit) {
            try { action() } catch (error: RuntimeException) {
                if (failure == null) failure = error else failure?.addSuppressed(error)
            }
        }
        // Try every cleanup step, even if the native service has already failed.
        attempt { checkStatus("disable", effect.setEnabled(false)) }
        attempt { checkStatus("remove capture listener", effect.setDataCaptureListener(null, 0, false, false)) }
        attempt { effect.release() }
        failure?.let { throw it }
    }

    private fun checkStatus(operation: String, status: Int) {
        if (status != Visualizer.SUCCESS) throw AudioCaptureException("Visualizer $operation failed (status $status)")
    }

    private companion object { const val MAX_CAPTURE_SIZE = 4096 }
}
