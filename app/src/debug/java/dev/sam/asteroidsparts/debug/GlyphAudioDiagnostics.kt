package dev.sam.asteroidsparts.debug

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import dev.sam.asteroidsparts.features.glyph.audio.AudioCaptureProbe
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeEnvironment
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeSnapshot
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeStatus
import dev.sam.asteroidsparts.features.glyph.audio.VisualizerAudioCapture
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Activity-owned audio diagnostics, completely independent of the GlyphAdapter binding. */
internal class GlyphAudioDiagnostics(private val activity: Activity, layout: LinearLayout) : AutoCloseable {
    private val audio = requireNotNull(activity.getSystemService(AudioManager::class.java))
    private val controller = GlyphController.get(activity)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var policyJob: Job? = null
    private var resumed = false
    private var closed = false
    private var registered = false
    private var pendingPermissionStart = false
    private var environment = AudioProbeEnvironment()
    private val rates = listOf(5, 10, 20)
    private val ratePicker = Spinner(activity)
    private val metrics = TextView(activity)
    private val startButton = Button(activity)
    private val stopButton = Button(activity)
    private var latest = AudioProbeSnapshot()
    private var lastWaveformAt = 0L
    private var lastFftAt = 0L
    private val renderTask = Runnable { render() }
    private val healthCheck = object : Runnable {
        override fun run() {
            if (!resumed || closed || latest.status != AudioProbeStatus.CAPTURING) return
            refreshEnvironment() // Recheck permission/music even if a system callback was missed.
            if (latest.status != AudioProbeStatus.CAPTURING) return
            val now = SystemClock.uptimeMillis()
            if (now - lastWaveformAt >= 5_000 || now - lastFftAt >= 5_000) {
                probe.fail("Waveform or FFT callbacks stalled for 5 seconds; capture released. Try Stop/Start.")
            } else if (!handler.hasCallbacks(this)) handler.postDelayed(this, 1_000)
        }
    }
    private val probe = AudioCaptureProbe(::VisualizerAudioCapture, ::onChanged)
    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            if (resumed && registered) refreshEnvironment()
        }
    }

    init {
        layout.addView(TextView(activity).apply {
            text = "Audio capture diagnostics (debug only)"
            textSize = 20f
        })
        layout.addView(TextView(activity).apply {
            text = "Visualizer(0): internal playback only. Android calls RECORD_AUDIO the Microphone permission; " +
                "this probe does not use the microphone, save audio or drive LEDs. Keep music playing and Glyph policy enabled."
        })
        ratePicker.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item,
            rates.map { "$it Hz capture rate" })
        ratePicker.setSelection(1)
        layout.addView(ratePicker)
        startButton.text = "Start audio capture"
        startButton.setOnClickListener {
            if (!resumed || closed) return@setOnClickListener
            if (!hasPermission()) {
                pendingPermissionStart = true
                activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERMISSION_REQUEST)
            } else startCapture()
        }
        layout.addView(startButton)
        stopButton.text = "Stop audio capture"
        stopButton.setOnClickListener { pendingPermissionStart = false; probe.stop() }
        layout.addView(stopButton)
        metrics.setTextIsSelectable(true)
        layout.addView(metrics)
        render()
    }

    fun onResume() {
        if (closed) return
        resumed = true
        try {
            registered = true
            audio.registerAudioPlaybackCallback(playbackCallback, handler)
        } catch (error: RuntimeException) {
            unregisterPlayback()
            probe.fail("Playback observation unavailable (${error.javaClass.simpleName})")
            render()
            return
        }
        policyJob = scope.launch { controller.policy.collect { refreshEnvironment() } }
        refreshEnvironment()
        if (pendingPermissionStart && hasPermission()) {
            pendingPermissionStart = false
            startCapture()
        }
        render()
    }

    fun onPause() {
        resumed = false
        policyJob?.cancel(); policyJob = null
        unregisterPlayback()
        environment = environment.copy(foreground = false)
        probe.updateEnvironment(environment)
        handler.removeCallbacks(healthCheck)
        handler.removeCallbacks(renderTask)
        render()
    }

    fun onStop() { pendingPermissionStart = false }

    fun onPermissionResult(requestCode: Int, grantResults: IntArray): Boolean {
        if (requestCode != PERMISSION_REQUEST) return false
        if (closed || !pendingPermissionStart) return true
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && hasPermission()) {
            if (resumed) {
                pendingPermissionStart = false
                startCapture()
            } // Otherwise onResume starts only this explicitly requested permission flow.
        } else {
            pendingPermissionStart = false
            probe.permissionDenied()
        }
        return true
    }

    private fun hasPermission() = activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    private fun startCapture() {
        if (!registered || !resumed || closed) return
        if (refreshEnvironment()) probe.start(rates[ratePicker.selectedItemPosition])
    }

    private fun refreshEnvironment(): Boolean {
        if (closed) return false
        return try {
            environment = AudioProbeEnvironment(resumed, hasPermission(),
                controller.policy.value is GlyphRuntimePolicy.Allowed, audio.isMusicActive)
            probe.updateEnvironment(environment)
            true
        } catch (error: RuntimeException) {
            probe.fail("Audio state query failed (${error.javaClass.simpleName})")
            false
        }
    }

    private fun onChanged(value: AudioProbeSnapshot) {
        val now = SystemClock.uptimeMillis()
        val statusChanged = latest.status != value.status
        if (value.waveformCallbacks != latest.waveformCallbacks || statusChanged) lastWaveformAt = now
        if (value.fftCallbacks != latest.fftCallbacks || statusChanged) lastFftAt = now
        latest = value
        if (statusChanged) {
            // Status only: never sample arrays, notification content or media identities.
            Log.d(TAG, "${value.status}: ${value.message}")
            handler.removeCallbacks(renderTask)
            render()
        } else if (!handler.hasCallbacks(renderTask)) {
            handler.postDelayed(renderTask, 250) // Conflate UI refreshes; no raw-buffer queue.
        }
        if (value.status == AudioProbeStatus.CAPTURING && !handler.hasCallbacks(healthCheck)) {
            handler.postDelayed(healthCheck, 1_000)
        } else if (value.status != AudioProbeStatus.CAPTURING) handler.removeCallbacks(healthCheck)
    }

    private fun render() {
        val state = latest
        val format = state.format
        fun decimal(value: Double) = String.format(Locale.ROOT, "%.4f", value)
        metrics.text = buildString {
            appendLine("${state.status}: ${state.message}")
            appendLine("Music active (AudioManager): ${state.musicActive}")
            appendLine("Capture rate: requested ${state.requestedRateHz} Hz; configured ${format?.let { it.captureRateMilliHz / 1000.0 } ?: "—"} Hz")
            appendLine("Capture size: ${format?.captureSize ?: "—"} samples")
            appendLine("RMS amplitude (0–1, as played): ${decimal(state.rms)}")
            appendLine("FFT peak magnitude (8-bit bin units): ${decimal(state.fftPeak)}")
            appendLine("Last sampling frequency: waveform ${state.waveformSamplingRateMilliHz / 1000.0} Hz; FFT ${state.fftSamplingRateMilliHz / 1000.0} Hz")
            appendLine("Effect sampling frequency: ${format?.let { it.samplingRateMilliHz / 1000.0 } ?: "—"} Hz")
            append("Callbacks: waveform ${state.waveformCallbacks}; FFT ${state.fftCallbacks}; total ${state.waveformCallbacks + state.fftCallbacks}")
        }
        startButton.isEnabled = resumed && registered && !probe.requested
        stopButton.isEnabled = resumed && probe.requested
        ratePicker.isEnabled = !probe.requested
    }

    private fun unregisterPlayback() {
        if (!registered) return
        registered = false
        try { audio.unregisterAudioPlaybackCallback(playbackCallback) }
        catch (error: RuntimeException) { Log.w(TAG, "Playback observer cleanup failed (${error.javaClass.simpleName})") }
    }

    override fun close() {
        if (closed) return
        onPause()
        pendingPermissionStart = false
        closed = true
        probe.close()
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
    }

    private companion object {
        const val PERMISSION_REQUEST = 905
        const val TAG = "GlyphAudioCapture"
    }
}
