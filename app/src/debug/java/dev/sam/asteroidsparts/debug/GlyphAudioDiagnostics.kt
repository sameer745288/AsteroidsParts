package dev.sam.asteroidsparts.debug

import android.Manifest
import android.app.Activity
import android.content.Intent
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
import dev.sam.asteroidsparts.features.glyph.audio.AudioCaptureOwnership
import dev.sam.asteroidsparts.features.glyph.audio.AudioCaptureProbe
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeEnvironment
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeSnapshot
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeStatus
import dev.sam.asteroidsparts.features.glyph.audio.VisualizerAudioCapture
import dev.sam.asteroidsparts.features.glyph.audio.analysis.VisualizerFftAnalyzer
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import java.util.Locale
import kotlin.math.roundToInt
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
    private var musicJob: Job? = null
    private var pendingMusicStart = false
    private val musicStartButton = Button(activity)
    private val musicStopButton = Button(activity)
    private val musicStatus = TextView(activity)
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
    private lateinit var visualization: GlyphMusicVisualizationPreview
    private var latest = AudioProbeSnapshot()
    private var lastWaveformAt = 0L
    private var lastFftAt = 0L
    private val bandLabels = VisualizerFftAnalyzer().let { spectrum ->
        List(15) { "${spectrum.bandLowerHz(it).roundToInt()}–${spectrum.bandUpperHz(it).roundToInt()} Hz" }
    }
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
    private val probe = AudioCaptureProbe({
        AudioCaptureOwnership.shared.session(AudioCaptureOwnership.Owner.DIAGNOSTICS, ::VisualizerAudioCapture)
    }, ::onChanged, SystemClock::elapsedRealtime)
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
        layout.addView(TextView(activity).apply {
            text = "Physical music visualization (debug foreground monitor)"
            textSize = 20f
        })
        layout.addView(TextView(activity).apply {
            text = "Enable Music Visualizer and choose its mode in Music & audio first. " +
                "This explicit monitor drives physical LEDs through shared arbitration and continues after leaving diagnostics. " +
                "Stop it before starting the foreground audio preview. No microphone audio is used."
        })
        musicStartButton.text = "Start physical music monitor"
        musicStartButton.setOnClickListener {
            if (!resumed || closed) return@setOnClickListener
            if (!hasPermission() || activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED) {
                pendingPermissionStart = false
                pendingMusicStart = true
                activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.POST_NOTIFICATIONS), PERMISSION_REQUEST)
            } else startMusicMonitor()
        }
        musicStopButton.text = "Stop physical music monitor"
        musicStopButton.setOnClickListener {
            pendingMusicStart = false
            activity.stopService(Intent(activity, GlyphMusicVisualizationService::class.java))
        }
        layout.addView(musicStartButton)
        layout.addView(musicStopButton)
        layout.addView(musicStatus)
        visualization = GlyphMusicVisualizationPreview(activity, layout)
        metrics.setTextIsSelectable(true)
        layout.addView(metrics)
        render()
    }

    fun onResume() {
        if (closed) return
        resumed = true
        visualization.setResumed(true)
        musicJob = scope.launch {
            GlyphMusicVisualizationService.state.collect { render() }
        }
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
        if (pendingMusicStart && hasPermission()) {
            pendingMusicStart = false
            startMusicMonitor()
        }
        render()
    }

    fun onPause() {
        resumed = false
        visualization.setResumed(false)
        policyJob?.cancel(); policyJob = null
        musicJob?.cancel(); musicJob = null
        unregisterPlayback()
        environment = environment.copy(foreground = false)
        probe.updateEnvironment(environment)
        handler.removeCallbacks(healthCheck)
        handler.removeCallbacks(renderTask)
        render()
    }

    fun onStop() { pendingPermissionStart = false; pendingMusicStart = false }

    fun onPermissionResult(requestCode: Int, grantResults: IntArray): Boolean {
        if (requestCode != PERMISSION_REQUEST) return false
        if (closed) return true
        if (pendingMusicStart) {
            if (hasPermission()) {
                if (resumed) { pendingMusicStart = false; startMusicMonitor() }
            } else {
                pendingMusicStart = false
                musicStatus.text = "RECORD_AUDIO denied; monitor not started"
            }
            return true
        }
        if (!pendingPermissionStart) return true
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

    private fun startMusicMonitor() {
        if (!resumed || closed) return
        pendingPermissionStart = false
        probe.stop() // Synchronous release before the service can request the single capture lease.
        try {
            activity.startForegroundService(Intent(activity, GlyphMusicVisualizationService::class.java)
                .setAction(GlyphMusicVisualizationService.ACTION_START))
        } catch (error: RuntimeException) {
            musicStatus.text = "Monitor start restricted (${error.javaClass.simpleName}); retry while diagnostics is visible"
            Log.w("GlyphMusic", musicStatus.text.toString())
        }
    }

    private fun startCapture() {
        if (!registered || !resumed || closed || GlyphMusicVisualizationService.state.value.active) return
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
        visualization.onSnapshot(value)
        val now = SystemClock.uptimeMillis()
        val statusChanged = latest.status != value.status
        if (value.waveformCallbacks != latest.waveformCallbacks || statusChanged) lastWaveformAt = now
        if (value.fftCallbacks != latest.fftCallbacks || statusChanged) lastFftAt = now
        val summary = value.intervalSummary
        if (summary != null && summary !== latest.intervalSummary) {
            Log.d(TAG, String.format(Locale.ROOT,
                "Analysis interval=%dms wf=%d valid=%d rejected=%d rmsLast=%.4f rmsPeak=%.4f " +
                    "dominantPeakBand=%s meanEnergy[bass=%.6g mid=%.6g treble=%.6g] " +
                    "beatEvents=%d beatRmsMin=%s pairDeliverySkewMax=%sms gainLast=%s silentLast=%s",
                summary.durationMs, summary.waveformCount, summary.validFrames, summary.rejectedFrames,
                summary.lastRms, summary.peakRms,
                if (summary.dominantPeakBand >= 0) "${summary.dominantPeakBand + 1}(${bandLabels[summary.dominantPeakBand]})" else "none",
                summary.meanBassEnergy, summary.meanMidrangeEnergy, summary.meanTrebleEnergy,
                summary.beatEvents, summary.minimumBeatRms?.let { String.format(Locale.ROOT, "%.4f", it) } ?: "none",
                summary.maximumDeliverySkewMs?.toString() ?: "none",
                summary.lastGain?.let { String.format(Locale.ROOT, "%.2f", it) } ?: "none", summary.lastSilent ?: "none"))
        }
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
            appendLine("Callbacks: waveform ${state.waveformCallbacks}; FFT ${state.fftCallbacks}; total ${state.waveformCallbacks + state.fftCallbacks}")
            val a = state.analysis
            appendLine("Analysis valid: ${a.validInput}; silence: ${a.silent}; clipped: ${a.clipped}")
            appendLine("Normalized amplitude: ${decimal(a.normalizedAmplitude)}; gain: ${decimal(a.normalizationGain)}")
            appendLine("Smoothed intensity: ${decimal(a.smoothedIntensity)}")
            appendLine("Energy: bass ${decimal(a.bassEnergy)}; mid ${decimal(a.midrangeEnergy)}; treble ${decimal(a.trebleEnergy)}")
            val dominant = a.dominantBandIndex.takeIf { it >= 0 }?.let { "${it + 1} (${bandLabels[it]})" } ?: "none"
            appendLine("Dominant band: $dominant; callback delivery skew: ${a.deliverySkewMs ?: "—"} ms")
            state.intervalSummary?.let { s ->
                appendLine("Last interval ${s.durationMs} ms: RMS peak ${decimal(s.peakRms)}; beats ${s.beatEvents}; rejected pairs ${s.rejectedFrames}")
                val peakBand = s.dominantPeakBand.takeIf { it >= 0 }?.let { "${it + 1} (${bandLabels[it]})" } ?: "none"
                appendLine("Interval strongest band: $peakBand")
                appendLine("Interval mean energy: bass ${decimal(s.meanBassEnergy)}; mid ${decimal(s.meanMidrangeEnergy)}; treble ${decimal(s.meanTrebleEnergy)}")
            }
            val beatAge = a.lastBeatTimeMs?.let { "${SystemClock.elapsedRealtime() - it} ms ago" } ?: "none"
            appendLine("Beat events: ${a.beatCount}; last: $beatAge")
            appendLine("15 logarithmic bands (levels 0–1):")
            for (band in bandLabels.indices) appendLine("${band + 1}. ${bandLabels[band]}: ${decimal(a.bandLevel(band))}")
        }
        val monitorState = GlyphMusicVisualizationService.state.value
        musicStatus.text = monitorState.message
        musicStartButton.isEnabled = resumed && !monitorState.active
        musicStopButton.isEnabled = resumed && monitorState.active
        startButton.isEnabled = resumed && registered && !probe.requested && !monitorState.active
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
        pendingMusicStart = false
        closed = true
        probe.close()
        visualization.close()
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
    }

    private companion object {
        const val PERMISSION_REQUEST = 905
        const val TAG = "GlyphAudioCapture"
    }
}
