package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import android.util.Log
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackResult
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Explicit foreground preview. Physical output shares the existing controller
 * reservation, and screen-only output never acquires or writes a hardware lease. */
internal suspend fun playAudioGlyphPreview(
    context: Context,
    animation: GlyphAnimation,
    audio: File,
    visualOnly: Boolean,
    onFrame: (GlyphFrame) -> Unit,
): Unit = withContext(Dispatchers.Main.immediate) {
    val app = context.applicationContext
    val controller = GlyphController.get(app)
    val callActive = { controller.callReserved.value || controller.cellularRinging.value }
    if (callActive()) return@withContext
    controller.withPreviewAudio {
        if (visualOnly) {
            playAudioClock(app, audio, animation, VisualOnlyGlyphHardware, 1, callActive, onFrame)
        } else {
            val result = controller.play { level ->
                withGlyphPreviewHardware(app) { hardware, _ ->
                    // Binding may take time. Don't start audio until the transport is ready.
                    if (controller.eligibleForOutput(level) && !callActive()) {
                        playAudioClock(app, audio, animation, hardware, level, callActive, onFrame)
                    }
                }
            }
            if (result != GlyphPlaybackResult.Completed) {
                Toast.makeText(app, "Glyph preview interrupted", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/** Main-thread MediaPlayer and transient audio focus; hardware writes use one
 * conflated IO worker. Stop sound before waiting for potentially slow LED cleanup. */
private suspend fun playAudioClock(
    context: Context,
    audio: File,
    animation: GlyphAnimation,
    hardware: GlyphHardware,
    brightness: Int,
    callActive: () -> Boolean,
    onFrame: (GlyphFrame) -> Unit,
) {
    val timeline = AudioPreviewTimeline(animation.frameCount)
    val manager = requireNotNull(context.getSystemService(AudioManager::class.java))
    val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    var focusLost = false
    val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attrs).setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener({ change ->
            if (change < 0) focusLost = true
        }, Handler(Looper.getMainLooper())).build()
    val player = MediaPlayer()
    var focused = false
    fun abandonFocus() {
        if (!focused) return
        focused = false
        // Failure releasing audio focus must not skip writer cancellation or player release.
        runCatching { manager.abandonAudioFocusRequest(focus) }
            .onFailure { Log.w("GlyphAudioPreview", "Audio focus release failed", it) }
    }
    var completed = false
    var failed = false
    try {
        val prepared = CompletableDeferred<Unit>()
        player.setAudioAttributes(attrs)
        player.setOnPreparedListener { prepared.complete(Unit) }
        player.setOnCompletionListener { completed = true }
        player.setOnErrorListener { _, _, _ ->
            failed = true
            prepared.completeExceptionally(IllegalStateException("Audio preview failed"))
            true
        }
        // The result may be invalidated while leaving the screen. The open descriptor
        // pins the immutable snapshot for MediaPlayer even if the pathname is removed.
        audio.inputStream().use { player.setDataSource(it.fd) }
        player.prepareAsync()
        check(withTimeoutOrNull(5_000L) { prepared.await(); true } == true) { "Audio preparation timed out" }
        currentCoroutineContext().ensureActive()
        if (callActive()) return
        focused = manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        check(focused) { "Audio focus unavailable" }
        if (callActive() || focusLost) return
        coroutineScope {
            val pending = Channel<GlyphFrame>(Channel.CONFLATED)
            val writer = launch(Dispatchers.IO) {
                var previous: GlyphFrame? = null
                try {
                    for (frame in pending) {
                        ensureActive()
                        if (previous?.sameChannels(frame) != true) {
                            hardware.render(frame, brightness)
                            previous = frame
                        }
                    }
                } finally {
                    withContext(NonCancellable) { hardware.clear() }
                }
            }
            try {
                player.start()
                val started = SystemClock.elapsedRealtime()
                var lastProgress = started
                var previousPosition = -1
                while (!completed && !focusLost && !callActive()) {
                    ensureActive()
                    check(!failed) { "Audio preview failed" }
                    val position = player.currentPosition
                    // One pass is a complete preview, even when the tone loops itself.
                    if (AudioPreviewTimeline.restarted(previousPosition, position)) break
                    val now = SystemClock.elapsedRealtime()
                    if (position > previousPosition) {
                        previousPosition = position
                        lastProgress = now
                    }
                    // Long system tones are deliberately clipped for foreground preview.
                    if (position >= 30_000 ||
                        now - started >= 35_000L) break
                    check(now - lastProgress < 3_000L) { "Audio preview stalled" }
                    timeline.advance(position)?.let { index ->
                        val frame = if (index == animation.frameCount) GlyphFrame.Off else animation[index]
                        onFrame(frame)
                        pending.trySend(frame)
                    }
                    delay(8L)
                }
                check(!failed) { "Audio preview failed" }
            } finally {
                // Runs on Main before structured concurrency waits for IO cleanup.
                runCatching { player.stop() }
                abandonFocus()
                pending.cancel()
                writer.cancel()
                onFrame(GlyphFrame.Off)
            }
        }
    } finally {
        try { player.release() } finally {
            abandonFocus()
        }
    }
}
