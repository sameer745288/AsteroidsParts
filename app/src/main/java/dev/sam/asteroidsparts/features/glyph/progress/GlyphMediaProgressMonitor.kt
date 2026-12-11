package dev.sam.asteroidsparts.features.glyph.progress

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Main-thread, listener-scoped session observer; never controls the player's transport. */
internal class GlyphMediaProgressMonitor(context: Context, private val listener: ComponentName) {
    private val app = context.applicationContext
    private val manager = requireNotNull(app.getSystemService(MediaSessionManager::class.java))
    private val repository = GlyphSettingsRepository.get(app)
    private val controller = GlyphController.get(app)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val entries = linkedMapOf<MediaSession.Token, Entry>()
    private var connected = false
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var observedApps = emptySet<String>()
    private val registered: Boolean get() = sessionsListener != null
    private var closed = false
    private var tick: Job? = null
    private var lastPercent: Int? = null

    private inner class Entry(val session: MediaController) {
        var state = session.playbackState
        var metadata = session.metadata
        val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(value: PlaybackState?) {
                if (entries[session.sessionToken] !== this@Entry) return
                state = value
                safely { refresh() }
            }
            override fun onMetadataChanged(value: MediaMetadata?) {
                if (entries[session.sessionToken] !== this@Entry) return
                metadata = value
                safely { state = session.playbackState; refresh() }
            }
            override fun onSessionDestroyed() {
                if (entries[session.sessionToken] !== this@Entry) return
                entries.remove(session.sessionToken)
                unregister(this@Entry)
                safely { refresh() }
            }
        }
        fun progress(): MediaProgress? {
            val playback = state ?: return null
            val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: return null
            return MediaProgress(playback.position, duration, playback.lastPositionUpdateTime,
                playback.playbackSpeed, playback.state == PlaybackState.STATE_PLAYING)
        }
    }

    init {
        scope.launch { repository.state.collect { reconcile() } }
        scope.launch { controller.policy.collect { reconcile() } }
    }

    fun connect() {
        if (closed) return
        connected = true
        reconcile()
    }

    fun disconnect() {
        connected = false
        stopObserving()
    }

    fun close() {
        if (closed) return
        disconnect()
        closed = true
        scope.cancel()
    }

    private fun reconcile() {
        if (closed) return
        val settings = (repository.state.value as? GlyphSettingsState.Ready)?.settings
        val enabled = connected && settings?.enabled == true && settings.progressEnabled &&
            settings.mediaProgressEnabled && settings.mediaProgressApps.isNotEmpty() &&
            controller.policy.value is GlyphRuntimePolicy.Allowed
        if (!enabled) { stopObserving(); return }
        val selectedApps = checkNotNull(settings).mediaProgressApps.toSet()
        safely {
            val changed = observedApps != selectedApps
            observedApps = selectedApps
            if (!registered) {
                val callback = object : MediaSessionManager.OnActiveSessionsChangedListener {
                    override fun onActiveSessionsChanged(sessions: MutableList<MediaController>?) {
                        if (connected && sessionsListener === this) safely { replace(sessions.orEmpty()) }
                    }
                }
                sessionsListener = callback
                manager.addOnActiveSessionsChangedListener(callback, listener, handler)
                replace(manager.getActiveSessions(listener))
            } else if (changed) replace(manager.getActiveSessions(listener))
            else refresh()
        }
    }

    private fun safely(action: () -> Unit) {
        try { action() } catch (e: RuntimeException) {
            Log.w(TAG, "Media session observation failed", e)
            stopObserving()
        }
    }

    private fun unregister(entry: Entry) {
        try { entry.session.unregisterCallback(entry.callback) }
        catch (e: RuntimeException) { Log.w(TAG, "Media callback cleanup failed", e) }
    }

    private fun replace(sessions: List<MediaController>) {
        val selected = sessions.filter { it.packageName in observedApps }
        val tokens = selected.map { it.sessionToken }.toSet()
        entries.keys.filterNot { it in tokens }.forEach { token ->
            entries.remove(token)?.let(::unregister)
        }
        // Preserve the system's ordering (higher priority sessions first).
        val ordered = linkedMapOf<MediaSession.Token, Entry>()
        selected.forEach { session ->
            val token = session.sessionToken
            if (token !in ordered) {
                val entry = entries[token] ?: Entry(session).also {
                    entries[token] = it
                    session.registerCallback(it.callback, handler)
                }
                ordered[token] = entry
            }
        }
        entries.clear()
        entries.putAll(ordered)
        refresh()
    }

    private fun refresh() {
        val settings = (repository.state.value as? GlyphSettingsState.Ready)?.settings
        val now = SystemClock.elapsedRealtime()
        val active = if (registered && connected && settings?.enabled == true && settings.progressEnabled &&
            settings.mediaProgressEnabled && controller.policy.value is GlyphRuntimePolicy.Allowed) {
            entries.values.asSequence().filter { it.session.packageName in settings.mediaProgressApps }
                .mapNotNull { it.progress() }.firstOrNull { it.fraction(now) != null }
        } else null
        val fraction = active?.fraction(now)
        controller.setPersistentFrame(GlyphPersistentSource.MEDIA_PROGRESS, if (fraction != null && settings != null)
            GlyphGeneratedPatterns.indicatorLevel(settings.progressStrip, fraction, settings.progressDirection) else null)
        val percent = fraction?.let { (it * 100).toInt() }
        if (percent != lastPercent) {
            lastPercent = percent
            Log.d(TAG, "Media progress=${percent?.let { "$it%" } ?: "none"}")
        }
        tick?.cancel(); tick = null
        val delayMs = if (settings != null) active?.nextRefreshDelayMs(now, settings.progressStrip.channels.count()) else null
        if (delayMs != null) tick = scope.launch {
            delay(delayMs)
            tick = null
            safely { refresh() }
        }
    }

    private fun stopObserving() {
        val callback = sessionsListener
        sessionsListener = null
        observedApps = emptySet()
        if (callback != null) {
            try { manager.removeOnActiveSessionsChangedListener(callback) }
            catch (e: RuntimeException) { Log.w(TAG, "Media session listener cleanup failed", e) }
        }
        val previous = entries.values.toList()
        entries.clear()
        previous.forEach(::unregister)
        tick?.cancel(); tick = null
        controller.setPersistentFrame(GlyphPersistentSource.MEDIA_PROGRESS, null)
        if (lastPercent != null) Log.d(TAG, "Media progress=none")
        lastPercent = null
    }

    private companion object { const val TAG = "GlyphMediaProgress" }
}
