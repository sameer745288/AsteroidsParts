package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.widget.Toast
import java.io.File
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.sam.asteroidsparts.features.glyph.components.GlyphPreviewLevels
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

/** Explicit, foreground-only playback for the existing settings-page cards. */
@Composable
internal fun glyphCardPreviewLevels(
    playing: Boolean,
    enabled: Boolean,
    brightness: Float,
    category: String,
    pattern: String,
    reverse: Boolean = false,
    notificationPattern: String = "Sharp",
    onFinished: () -> Unit,
): GlyphPreviewLevels? {
    val request = remember(category, pattern, reverse, notificationPattern) {
        listOf(category, pattern, reverse, notificationPattern)
    }
    val frame = glyphPreviewFrame(playing, enabled, brightness, request, onFinished) { context, onFrame ->
        val source = GlyphPreviewSource.resolve(category, pattern, notificationPattern)
        playGlyphPreview(context, source.path, reverse, source.forwardReverse,
            onTransport = { physical ->
                if (!physical) Log.d("GlyphCardPreview", "Visual-only preview")
            }, onFrame = onFrame)
    }
    return frame?.toPreviewLevels(brightness)
}

/** Sound is opt-in through the explicit global alert preview controls. Pickers
 * and per-app/contact cards continue to preview just their selected patterns. */
@Composable
internal fun glyphAlertPreviewLevels(
    playing: Boolean,
    enabled: Boolean,
    brightness: Float,
    category: String,
    pattern: String,
    sync: Boolean,
    reverse: Boolean,
    onFinished: () -> Unit,
): GlyphPreviewLevels? {
    val request = remember(category, pattern, sync, reverse) {
        listOf(category, pattern, sync, reverse)
    }
    val frame = glyphPreviewFrame(playing, enabled, brightness, request, onFinished) { context, onFrame ->
        playAlertAudioPreview(context, category, pattern, sync, reverse, onFrame)
    }
    return frame?.toPreviewLevels(brightness)
}

internal fun GlyphFrame.toPreviewLevels(brightness: Float): GlyphPreviewLevels {
    val channels = previewChannels(brightness)
    fun peak(strip: GlyphStrip) = strip.channels.maxOf { channels[it] }
    return GlyphPreviewLevels(peak(GlyphStrip.UPPER_LEFT), peak(GlyphStrip.RIGHT),
        peak(GlyphStrip.LOWER_LEFT), channels)
}

/** Generated previews reuse the exact same lifecycle and exclusive playback path as CSV cards.
 * An [isolated] visual-only preview does not read or wait for the device's Glyph state at all. */
@Composable
internal fun glyphGeneratedPreviewFrame(
    playing: Boolean,
    enabled: Boolean,
    brightness: Float,
    animation: GlyphAnimation,
    visualOnly: Boolean = false,
    isolated: Boolean = false,
    onFinished: () -> Unit,
): GlyphFrame? {
    require(visualOnly || !isolated)
    val request = remember(animation, visualOnly) { animation to visualOnly }
    return glyphPreviewFrame(playing, enabled, brightness, request, onFinished, isolated) { context, onFrame ->
        if (visualOnly) GlyphPlaybackEngine(VisualOnlyGlyphHardware).play(animation, 1, onFrame = onFrame)
        else playGeneratedGlyphPreview(context, animation, onFrame = onFrame)
    }
}

/** Auto Generator audio is foreground-only and uses the same lifecycle owner. */
@Composable
internal fun glyphAudioPreviewFrame(
    playing: Boolean,
    animation: GlyphAnimation,
    audio: File,
    visualOnly: Boolean,
    onFinished: () -> Unit,
): GlyphFrame? {
    val request = remember(animation, audio, visualOnly) { Triple(animation, audio, visualOnly) }
    // Brightness is projected by the caller. It must not restart the audio clock;
    // the physical controller cancels its session on effective brightness changes.
    return glyphPreviewFrame(playing, true, 0f, request, onFinished) { context, onFrame ->
        playAudioGlyphPreview(context, animation, audio, visualOnly, onFrame)
    }
}

@Composable
private fun glyphPreviewFrame(
    playing: Boolean,
    enabled: Boolean,
    brightness: Float,
    request: Any,
    onFinished: () -> Unit,
    isolated: Boolean = false,
    play: suspend (Context, (GlyphFrame) -> Unit) -> Unit,
): GlyphFrame? {
    val context = LocalContext.current
    val activity = remember(context) { context.cardPreviewActivity() }
    val latestFinished by rememberUpdatedState(onFinished)
    // Only the current request can publish frames or finish its UI. Neither a
    // previous feature nor a replaced request can reuse this attempt or flow.
    val attempt = remember(playing, enabled, brightness, request, activity) { PreviewAttempt() }
    val latestAttempt by rememberUpdatedState(attempt)
    val frames = remember(attempt) { MutableStateFlow(GlyphFrame.Off) }
    val frame by frames.collectAsState()

    DisposableEffect(activity, attempt) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_DESTROY) {
                attempt.finish {
                    frames.value = GlyphFrame.Off
                    if (playing && latestAttempt === attempt) latestFinished()
                }
                attempt.cancelPlayback()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose {
            attempt.dispose()
            activity?.lifecycle?.removeObserver(observer)
        }
    }
    LaunchedEffect(attempt) {
        if (!playing) return@LaunchedEffect
        try {
            if (!enabled || activity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) != true) {
                return@LaunchedEffect
            }
            val onFrame = { next: GlyphFrame -> attempt.publish { frames.value = next } }
            if (isolated) coroutineScope {
                // An attempt publishes frames only for the playback attached to it.
                if (attempt.attach(checkNotNull(coroutineContext[Job]))) play(context, onFrame)
            }
            else runForegroundGlyphPreview(context, attempt) { play(context, onFrame) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            attempt.finish {
                frames.value = GlyphFrame.Off
                if (latestAttempt === attempt) {
                    Log.w("GlyphCardPreview", "Preview failed", e)
                    Toast.makeText(context, "Unable to play Glyph preview", Toast.LENGTH_SHORT).show()
                    latestFinished()
                }
            }
        } finally {
            attempt.finish {
                frames.value = GlyphFrame.Off
                if (latestAttempt === attempt) latestFinished()
            }
        }
    }
    return if (playing && enabled) frame else null
}

private tailrec fun Context.cardPreviewActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.cardPreviewActivity()
    else -> null
}


/** Indicator and CSV previews use exactly the same channel projection. */
internal fun GlyphFrame.indicatorPreviewLevels(brightness: Float): GlyphPreviewLevels =
    toPreviewLevels(brightness)

/** Pending settings commits must not start a new preview after a window has paused. */
@Composable
internal fun OnGlyphPreviewPause(onPause: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.cardPreviewActivity() }
    val latestPause by rememberUpdatedState(onPause)
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_DESTROY) latestPause()
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
}
