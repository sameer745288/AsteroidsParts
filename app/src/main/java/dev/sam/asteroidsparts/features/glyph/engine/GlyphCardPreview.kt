package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.sam.asteroidsparts.features.glyph.components.GlyphPreviewLevels
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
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
    val context = LocalContext.current
    val activity = remember(context) { context.cardPreviewActivity() }
    val latestFinished by rememberUpdatedState(onFinished)
    val activeJob = remember { arrayOfNulls<Job>(1) }
    val frames = remember(playing, enabled, brightness, category, pattern, reverse, notificationPattern) {
        MutableStateFlow(GlyphFrame.Off)
    }
    val frame by frames.collectAsState()

    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_DESTROY) {
                activeJob[0]?.cancel()
                latestFinished()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose {
            activeJob[0]?.cancel()
            activity?.lifecycle?.removeObserver(observer)
            latestFinished()
        }
    }

    LaunchedEffect(frames, activity) {
        if (!playing) return@LaunchedEffect
        if (!enabled || activity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) != true) {
            latestFinished()
            return@LaunchedEffect
        }
        val job = currentCoroutineContext()[Job]
        activeJob[0] = job
        try {
            val source = GlyphPreviewSource.resolve(category, pattern, notificationPattern)
            playGlyphPreview(context, source.path, brightness, reverse, source.forwardReverse,
                onTransport = { physical ->
                    if (!physical) Log.d("GlyphCardPreview", "Visual-only preview")
                },
                onFrame = { frames.value = it })
            latestFinished()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("GlyphCardPreview", "Preview failed", e)
            Toast.makeText(context, "Unable to play Glyph preview", Toast.LENGTH_SHORT).show()
            latestFinished()
        } finally {
            frames.value = GlyphFrame.Off
            if (activeJob[0] === job) activeJob[0] = null
        }
    }
    if (!playing || !enabled) return null
    val strips = frame.previewStrips(brightness)
    return GlyphPreviewLevels(strips.upperLeft, strips.right, strips.lowerLeft)
}

private tailrec fun Context.cardPreviewActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.cardPreviewActivity()
    else -> null
}
