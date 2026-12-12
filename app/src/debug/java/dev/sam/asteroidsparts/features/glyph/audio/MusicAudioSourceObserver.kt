package dev.sam.asteroidsparts.features.glyph.audio

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import dev.sam.asteroidsparts.debug.GlyphVoipNotificationService
import kotlinx.coroutines.*

/** Visible-screen observer using the existing listener's consent, never another listener.
 * No metadata (title, artist, notification contents) is requested, logged or persisted.
 */
internal fun observeMusicAudioSources(context: Context, onChanged: (AudioSourceState) -> Unit): AutoCloseable =
    MusicAudioSourceObserver(context.applicationContext, onChanged)

private class MusicAudioSourceObserver(
    private val context: Context, private val onChanged: (AudioSourceState) -> Unit,
) : AutoCloseable {
    private val handler = Handler(Looper.getMainLooper())
    private val audio = requireNotNull(context.getSystemService(AudioManager::class.java))
    private val sessions = requireNotNull(context.getSystemService(MediaSessionManager::class.java))
    private val listener = ComponentName(context, GlyphVoipNotificationService::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val entries = linkedMapOf<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var closed = false
    private var registeredSessions = false
    private var registeredPlayback = false
    private var publication: Job? = null
    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { if (!closed) replace(it.orEmpty()) }
    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            if (!closed) { connectSessions(); publish() }
        }
    }

    init {
        try {
            registeredPlayback = true
            audio.registerAudioPlaybackCallback(playback, handler)
            connectSessions()
            publish()
        } catch (_: RuntimeException) {
            close()
            onChanged(AudioSourceState())
        }
    }

    private fun connectSessions() {
        if (closed || registeredSessions) return
        try {
            sessions.addOnActiveSessionsChangedListener(changed, listener, handler)
            registeredSessions = true
            replace(sessions.getActiveSessions(listener))
        } catch (_: RuntimeException) {
            if (registeredSessions) runCatching { sessions.removeOnActiveSessionsChangedListener(changed) }
            registeredSessions = false
            replace(emptyList()) // No accessible sessions: global/System audio fallback.
        }
    }

    private fun replace(controllers: List<MediaController>) {
        if (closed) return
        entries.values.forEach { (controller, callback) -> runCatching { controller.unregisterCallback(callback) } }
        entries.clear()
        for (controller in controllers.take(32)) {
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (!closed && entries[controller.sessionToken]?.second === this) publish()
                }
                override fun onSessionDestroyed() {
                    if (closed || entries[controller.sessionToken]?.second !== this) return
                    entries.remove(controller.sessionToken)
                    runCatching { controller.unregisterCallback(this) }
                    publish()
                }
            }
            try {
                controller.registerCallback(callback, handler)
                entries[controller.sessionToken] = controller to callback
            } catch (_: RuntimeException) { runCatching { controller.unregisterCallback(callback) } }
        }
        publish()
    }

    private fun publish() {
        if (closed) return
        val musicActive = runCatching { audio.isMusicActive }.getOrDefault(false)
        val controllers = entries.values.map { it.first }
        publication?.cancel()
        publication = scope.launch {
            val candidates = withContext(Dispatchers.IO) {
                controllers.mapNotNull { controller ->
                    runCatching {
                        if (controller.playbackState?.state != PlaybackState.STATE_PLAYING ||
                            controller.playbackInfo?.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL) null
                        else {
                            val name = controller.packageName
                            val label = runCatching {
                                context.packageManager.getApplicationInfo(name, 0)
                                    .loadLabel(context.packageManager).toString()
                            }.getOrDefault("Unknown media app")
                            AudioSourceCandidate(name, label, playing = true, local = true)
                        }
                    }.getOrNull()
                }
            }
            if (!closed) onChanged(selectAudioSources(candidates, musicActive))
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        publication?.cancel()
        entries.values.forEach { (controller, callback) -> runCatching { controller.unregisterCallback(callback) } }
        entries.clear()
        if (registeredSessions) runCatching { sessions.removeOnActiveSessionsChangedListener(changed) }
        if (registeredPlayback) runCatching { audio.unregisterAudioPlaybackCallback(playback) }
        scope.cancel()
        onChanged(AudioSourceState())
    }
}
