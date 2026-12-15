package dev.sam.asteroidsparts.features.glyph.runtime

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.audio.MusicLiveState
import dev.sam.asteroidsparts.features.glyph.audio.MusicRateWindow
import dev.sam.asteroidsparts.features.glyph.audio.AudioCaptureOwnership
import dev.sam.asteroidsparts.features.glyph.audio.AudioProbeStatus
import dev.sam.asteroidsparts.features.glyph.audio.MusicMonitorEnvironment
import dev.sam.asteroidsparts.features.glyph.audio.MusicVisualizationMonitor
import dev.sam.asteroidsparts.features.glyph.audio.VisualizerAudioCapture
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Explicit foreground start only. Visualizer observes the output mix, never microphone PCM. */
abstract class LiveMusicService : Service() {
    protected abstract val diagnostics: Boolean
    protected abstract val openActivity: Class<*>
    protected abstract fun supported(): Boolean
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var audio: AudioManager
    private lateinit var controller: GlyphController
    private lateinit var repository: GlyphSettingsRepository
    private var monitor: MusicVisualizationMonitor? = null
    private var registeredPlayback = false
    private var registeredDevices = false
    private var closed = false
    private val rateWindow = MusicRateWindow()
    private var measuredCapture = 0L
    private var scheduledRenderAt: Long? = null
    private val render = object : Runnable {
        override fun run() {
            if (closed) return
            scheduledRenderAt = null
            monitor?.tick()
            schedule()
        }
    }
    private val health = object : Runnable {
        override fun run() {
            if (closed) return
            reconcile()
            monitor?.checkHealth()
            if (diagnostics) logMetrics()
            schedule()
        }
    }
    private val route = Runnable {
        if (!closed) {
            reconcile()
            monitor?.routeChanged()
        }
    }
    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            if (!closed && registeredPlayback) reconcile()
        }
    }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { if (added.any { it.isSink }) changed() }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { if (removed.any { it.isSink }) changed() }
        private fun changed() {
            // Initial registration/device churn is coalesced; never queue multiple restarts.
            if (closed || !registeredDevices) return
            handler.removeCallbacks(route)
            handler.postDelayed(route, 250)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        if (intent?.action != ACTION_START || !supported()) { stopSelf(); return START_NOT_STICKY }
        if (monitor != null) return START_NOT_STICKY
        try {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                throw SecurityException("RECORD_AUDIO required; start from a visible activity")
            showNotification()
            audio = requireNotNull(getSystemService(AudioManager::class.java))
            controller = GlyphController.get(this)
            repository = GlyphSettingsRepository.get(this)
            monitor = MusicVisualizationMonitor(
                createSession = {
                    AudioCaptureOwnership.shared.session(AudioCaptureOwnership.Owner.MUSIC, ::VisualizerAudioCapture)
                },
                publishFrame = { controller.setMusicFrame(it, monitor?.releaseReason ?: "stopped") },
                nowMillis = SystemClock::elapsedRealtime,
                onChanged = ::changed,
                onLiveState = MusicLiveState::publish,
            )
            registeredPlayback = true
            audio.registerAudioPlaybackCallback(playback, handler)
            registeredDevices = true
            audio.registerAudioDeviceCallback(devices, handler)
            scope.launch {
                combine(repository.state, controller.policy, controller.musicPresentationChanges()) { _, _, _ -> Unit }
                    .collect { reconcile() }
            }
            reconcile()
            monitor?.start()
        } catch (error: RuntimeException) {
            status.value = MusicMonitorStatus(false, "Start failed (${error.javaClass.simpleName}); retry from Music settings")
            Log.w(TAG, status.value.message)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun showNotification() {
        val manager = requireNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Glyph music",
            NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0,
            Intent(this, javaClass).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 1, Intent(this, openActivity),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        startForeground(609, Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Glyph music visualization active")
            .setContentText("Internal output mix only; use Music & audio settings. Stop to release capture.")
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    }

    private fun reconcile() {
        if (closed) return
        val target = monitor ?: return
        try {
            val settings = (repository.state.value as? GlyphSettingsState.Ready)?.settings
            if (!diagnostics && repository.state.value !is GlyphSettingsState.Loading && (settings?.enabled != true || !settings.musicVisualizerEnabled || !supported())) {
                target.stop()
                stopSelf()
                return
            }
            target.update(MusicMonitorEnvironment(
                enabled = settings?.musicVisualizerEnabled == true,
                policyAllowed = controller.policy.value is GlyphRuntimePolicy.Allowed,
                permissionGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                musicActive = audio.isMusicActive,
                presentationAvailable = controller.canPresentMusic(),
                presentationEpoch = controller.musicPresentationEpoch,
            ), settings?.musicVisualizerMode
                ?: dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode.BEAT_TRIGGER,
                settings?.musicAnimationStyle ?: dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle.BRIGHTNESS_PULSE)
            if (target.running && target.snapshot.status == AudioProbeStatus.PERMISSION_REQUIRED) {
                status.value = MusicMonitorStatus(false, "Audio permission lost; tap Start to request it again")
                stopSelf()
            }
        } catch (error: RuntimeException) {
            Log.w(TAG, "Audio environment failed (${error.javaClass.simpleName}); stopping")
            stopSelf()
        }
    }

    private fun changed() {
        val target = monitor ?: return
        if (target.snapshot.status == AudioProbeStatus.CAPTURING && target.captureStarts != measuredCapture) {
            measuredCapture = target.captureStarts
            rateWindow.reset(SystemClock.elapsedRealtime(), counters(target))
        } else if (target.snapshot.status != AudioProbeStatus.CAPTURING) rateWindow.clear()
        val value = MusicMonitorStatus(target.running, "${target.snapshot.status}: ${target.snapshot.message}")
        if (status.value != value) {
            status.value = value
            if (diagnostics) Log.d(TAG, value.message)
        }
        schedule()
    }

    private fun schedule() {
        if (closed) return
        val now = SystemClock.elapsedRealtime()
        val due = monitor?.nextWakeDelayMs()?.let { now + it }
        if (due == null) {
            handler.removeCallbacks(render); scheduledRenderAt = null
        } else if (scheduledRenderAt == null || due < checkNotNull(scheduledRenderAt)) {
            handler.removeCallbacks(render)
            scheduledRenderAt = due
            handler.postDelayed(render, (due - now).coerceAtLeast(1))
        }
        val capturing = monitor?.snapshot?.status == AudioProbeStatus.CAPTURING
        if (capturing && !handler.hasCallbacks(health)) handler.postDelayed(health, 1000)
        else if (!capturing) handler.removeCallbacks(health)
    }

    private fun counters(target: MusicVisualizationMonitor): LongArray {
        val metrics = controller.musicOutputMetrics
        return longArrayOf(target.waveformCallbacks, target.fftCallbacks, target.validAnalysisUpdates,
            target.renderedFrames, target.uniqueFrames, target.submittedFrames, target.duplicateFrames,
            metrics.writes.get(), metrics.writeNanos.get(), target.renderClock.intervalCount, target.renderClock.intervalTotalMs)
    }

    private fun logMetrics() {
        val target = monitor ?: return
        val sample = rateWindow.take(SystemClock.elapsedRealtime(), counters(target)) ?: return
        val metrics = controller.musicOutputMetrics
        val clock = target.renderClock
        Log.d(TAG, String.format(Locale.ROOT,
            "activeInterval=%dms waveformHz=%.1f fftHz=%.1f analysisHz=%.1f renderAttemptsHz=%.1f " +
                "uniqueHz=%.1f submittedHz=%.1f duplicateHz=%.1f writesHz=%.1f animatedCadenceHz=%.1f " +
                "captureStarts=%d offered=%d writes=%d conflated=%d cancelled=%d failedWrites=%d transportDuplicates=%d " +
                "openAttempts=%d opened=%d closeAttempts=%d closed=%d meanWriteMs=%.2f peakWriteMsLifetime=%.2f " +
                "renderInterval[min=%d mean=%.2f max=%d]ms missedSlots=%d peakLateness=%dms reasons=%s",
            sample.durationMs, sample.rate(0), sample.rate(1), sample.rate(2), sample.rate(3),
            sample.rate(4), sample.rate(5), sample.rate(6), sample.rate(7),
            if (sample.deltas[10] == 0L) 0.0 else sample.deltas[9] * 1000.0 / sample.deltas[10], target.captureStarts,
            metrics.offered.get(), metrics.writes.get(), metrics.conflated.get(), metrics.cancelled.get(),
            metrics.failedWrites.get(), metrics.duplicateWrites.get(), metrics.openAttempts.get(), metrics.opened.get(),
            metrics.closeAttempts.get(), metrics.closed.get(),
            if (sample.deltas[7] == 0L) 0.0 else sample.deltas[8] / 1e6 / sample.deltas[7],
            metrics.peakWriteNanos.get()/1e6,
            if (clock.intervalCount == 0L) 0 else clock.minimumIntervalMs,
            if (clock.intervalCount == 0L) 0.0 else clock.intervalTotalMs.toDouble()/clock.intervalCount,
            clock.maximumIntervalMs, clock.missedDeadlines, clock.maximumLatenessMs, metrics.reasons()))
        val live = MusicLiveState.state.value
        val raw = live.frame.copyChannels()
        val groups = dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip.entries.joinToString(" ") { strip ->
            val lit = strip.channels.count { raw[it] > 0 }
            val full = strip.channels.count { raw[it] == 4095 }
            "${strip.name}[lit=$lit full=$full peak=${strip.channels.maxOf { raw[it] }}]"
        }
        Log.d(TAG, "rawLast mode=${live.mode} style=${live.style} " +
            "analysisAgeMs=${live.analysis.fftTimestampMs?.let { SystemClock.elapsedRealtime() - it }} " +
            "activity=${live.analysis.smoothedIntensity} $groups; target frame, not driver acknowledgement")

    }

    override fun onDestroy() {
        closed = true
        monitor?.close()
        monitor = null
        if (::controller.isInitialized) controller.setMusicFrame(null, "service_destroyed")
        handler.removeCallbacksAndMessages(null)
        if (registeredPlayback) runCatching { audio.unregisterAudioPlaybackCallback(playback) }
        if (registeredDevices) runCatching { audio.unregisterAudioDeviceCallback(devices) }
        scope.cancel()
        if (status.value.active) status.value = MusicMonitorStatus(false, "Stopped; audio and music output released")
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "dev.sam.asteroidsparts.START_MUSIC_VISUALIZATION"
        private const val ACTION_STOP = "dev.sam.asteroidsparts.STOP_MUSIC_VISUALIZATION"
        private const val CHANNEL = "glyph_music"
        private const val TAG = "GlyphMusic"
        private val status = MutableStateFlow(MusicMonitorStatus(false, "Stopped"))
        internal val state = status.asStateFlow()
    }
}

internal data class MusicMonitorStatus(val active: Boolean, val message: String)
