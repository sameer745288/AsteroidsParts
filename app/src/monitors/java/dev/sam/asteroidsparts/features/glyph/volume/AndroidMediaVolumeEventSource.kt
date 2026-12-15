package dev.sam.asteroidsparts.features.glyph.volume

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/** Compatibility adapter for debug and the gated ROM variant. SDK 37 volume-group callbacks are privileged @SystemApi.
 * These internal broadcast strings are hints only, not a public Android compatibility
 * contract. No reflection or broadcast volume values. Only AudioManager is authoritative.
 * Local stream changes include supported Bluetooth/headphone absolute-volume updates;
 * remote MediaSession/Cast volume is intentionally not observed or attributed locally.
 */
internal class AndroidMediaVolumeEventSource(context: Context) : MediaVolumeEventSource {
    private val app = context.applicationContext
    private val audio = requireNotNull(app.getSystemService(AudioManager::class.java))
    private val handler = Handler(Looper.getMainLooper())

    override fun read() = MediaVolumeReading(
        current = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
        minimum = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC),
        maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        muted = audio.isStreamMute(AudioManager.STREAM_MUSIC), fixed = audio.isVolumeFixed,
    )

    override fun observe(onEvent: (MediaVolumeEvent) -> Unit): AutoCloseable {
        check(Looper.myLooper() == Looper.getMainLooper())
        var closed = false
        var receiverRegistered = false
        var devicesRegistered = false
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (closed) return
                if (intent.action == Intent.ACTION_SCREEN_ON) {
                    onEvent(MediaVolumeEvent.RECONCILE)
                    return
                }
                // Stream identity is only a filter. Never take an index/mute value from extras.
                if (intent.getIntExtra(STREAM_TYPE, -1) != AudioManager.STREAM_MUSIC) return
                when (intent.action) {
                    VOLUME_CHANGED, MUTE_CHANGED -> onEvent(MediaVolumeEvent.ADJUSTMENT)
                    DEVICES_CHANGED -> onEvent(MediaVolumeEvent.BASELINE)
                }
            }
        }
        val devices = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                if (!closed && added.any { it.isSink }) onEvent(MediaVolumeEvent.BASELINE)
            }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                if (!closed && removed.any { it.isSink }) onEvent(MediaVolumeEvent.BASELINE)
            }
        }
        val cleanup = AutoCloseable {
            if (!closed) {
                closed = true // Stale callbacks cannot enter even if unregister fails.
                try { if (receiverRegistered) app.unregisterReceiver(receiver) }
                finally { if (devicesRegistered) audio.unregisterAudioDeviceCallback(devices) }
            }
        }
        try {
            // AudioService sends these from system_server. No exported receiver is needed.
            app.registerReceiver(receiver, IntentFilter().apply {
                addAction(VOLUME_CHANGED); addAction(MUTE_CHANGED); addAction(DEVICES_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
            }, Context.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
            devicesRegistered = true // Attempt cleanup after a partially failed registration too.
            audio.registerAudioDeviceCallback(devices, handler)
        } catch (error: RuntimeException) {
            try { cleanup.close() } catch (failure: Exception) { error.addSuppressed(failure) }
            throw error
        }
        return cleanup
    }

    private companion object {
        const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        const val MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION"
        const val DEVICES_CHANGED = "android.media.STREAM_DEVICES_CHANGED_ACTION"
        const val STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
    }
}
