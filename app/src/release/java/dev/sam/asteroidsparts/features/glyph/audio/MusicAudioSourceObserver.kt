package dev.sam.asteroidsparts.features.glyph.audio

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper

/** Visible-screen playback status only. No release capture or diagnostic listener dependency. */
internal fun observeMusicAudioSources(context: Context, onChanged: (AudioSourceState) -> Unit): AutoCloseable {
    val audio = context.getSystemService(AudioManager::class.java)
    var closed = false
    fun refresh() {
        if (!closed) onChanged(AudioSourceState(musicActive = runCatching { audio?.isMusicActive == true }.getOrDefault(false)))
    }
    val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) = refresh()
    }
    runCatching { audio?.registerAudioPlaybackCallback(callback, Handler(Looper.getMainLooper())) }
    refresh()
    return AutoCloseable {
        closed = true
        runCatching { audio?.unregisterAudioPlaybackCallback(callback) }
        onChanged(AudioSourceState())
    }
}
