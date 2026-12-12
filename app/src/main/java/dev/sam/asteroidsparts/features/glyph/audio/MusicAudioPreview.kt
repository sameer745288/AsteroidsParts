package dev.sam.asteroidsparts.features.glyph.audio

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import android.content.Context
import android.content.ContextWrapper
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationDemo
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.calls.InstalledAppIcon
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.glyphGeneratedPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample

/** Separate subcomposition: live redraws cannot recompose the settings form below it.
 * There is no capture/FFT/visualization engine in the screen.
 */
@Composable
internal fun MusicAudioPreview(enabled: Boolean, glyphEnabled: Boolean, brightness: Float, mode: MusicVisualizationMode, style: MusicAnimationStyle) {
    val context = LocalContext.current
    val owner = remember(context) { context.musicLifecycleOwner() }
    var playing by remember { mutableStateOf(false) }
    val demoFrames = remember { MutableStateFlow<GlyphFrame?>(null) }
    val latestStop by rememberUpdatedState({ playing = false })
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_DESTROY) latestStop()
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MusicDevicePreview(playing, { playing = !playing }, { playing = false },
            enabled, glyphEnabled, brightness, mode, style, owner, demoFrames)
        MusicFrequencyPreview(enabled, owner, demoFrames)
    }
}

@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
private fun rememberLiveSnapshot(owner: LifecycleOwner?): State<MusicLiveSnapshot> =
    produceState(MusicLiveState.state.value.current(SystemClock.elapsedRealtime()), owner) {
        if (owner == null) return@produceState
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                MusicLiveState.state.sample(33).collectLatest { live ->
                    value = live.current(SystemClock.elapsedRealtime())
                    if (live.available(SystemClock.elapsedRealtime())) {
                        val expiry = checkNotNull(live.analysis.fftTimestampMs) + MusicLiveSnapshot.FRESH_MS + 1
                        delay((expiry - SystemClock.elapsedRealtime()).coerceAtLeast(1))
                        value = live.copy(capturing = false, frame = GlyphFrame.Off, analysis = AudioAnalysisFrame.empty())
                    }
                }
            } finally { value = MusicLiveSnapshot() }
        }
    }

@Composable
private fun MusicDevicePreview(
    playing: Boolean, toggle: () -> Unit, stop: () -> Unit,
    enabled: Boolean, glyphEnabled: Boolean, brightness: Float, mode: MusicVisualizationMode, style: MusicAnimationStyle, owner: LifecycleOwner?, demoFrames: MutableStateFlow<GlyphFrame?>,
) {
    val live by rememberLiveSnapshot(owner)
    val context = LocalContext.current
    val controller = remember(context) { GlyphController.get(context) }
    val allowed by produceState(false, controller, owner) {
        owner?.lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try { controller.policy.collect { value = it is GlyphRuntimePolicy.Allowed } }
            finally { value = false }
        }
    }
    val selection = remember { MusicPreviewSelection() }
    var kind by remember { mutableStateOf(MusicPreviewSelection.Kind.STOPPED) }
    LaunchedEffect(playing, enabled, glyphEnabled, allowed, live.capturing, live.analysis, live.epoch) {
        kind = selection.select(playing, glyphEnabled && allowed, live.copy(capturing = live.capturing && enabled),
            SystemClock.elapsedRealtime())
        if (kind == MusicPreviewSelection.Kind.WAITING) {
            val at = checkNotNull(selection.fallbackAt())
            delay((at - SystemClock.elapsedRealtime()).coerceAtLeast(1))
            kind = selection.select(playing, glyphEnabled && allowed, live.copy(capturing = live.capturing && enabled),
                SystemClock.elapsedRealtime())
        }
    }
    // Frame publications don't restart demo playback. Only the selected branch owns a preview request.
    val animation = remember(mode, style) { MusicVisualizationDemo.create(mode, style) }
    val demo = glyphGeneratedPreviewFrame(
        playing = playing && kind == MusicPreviewSelection.Kind.DEMO,
        enabled = glyphEnabled && allowed, brightness = brightness, animation = animation,
        visualOnly = selection.visualOnlyDemo(live.monitorRunning), onFinished = stop,
    )
    SideEffect { demoFrames.value = demo.takeIf { playing && kind == MusicPreviewSelection.Kind.DEMO } }
    DisposableEffect(demoFrames) { onDispose { demoFrames.value = null } }
    val frame = if (!playing || !glyphEnabled) GlyphFrame.Off else when (kind) {
        MusicPreviewSelection.Kind.LIVE -> if (live.mode == mode && live.style == style) live.frame else GlyphFrame.Off
        MusicPreviewSelection.Kind.DEMO -> demo ?: GlyphFrame.Off
        else -> GlyphFrame.Off
    }
    GlyphOptionPreviewCard(
        illuminated = playing && glyphEnabled, brightness = brightness, playing = playing,
        previewEnabled = glyphEnabled, onPreview = toggle, levels = frame.toPreviewLevels(brightness),
    )
}

@Composable
private fun MusicFrequencyPreview(enabled: Boolean, owner: LifecycleOwner?, demoFrames: StateFlow<GlyphFrame?>) {
    val demo by produceState<GlyphFrame?>(null, owner, demoFrames) {
        owner?.lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try { demoFrames.collect { value = it } } finally { value = null }
        }
    }
    // Analysis-only observation: a 30 Hz frame update does not invalidate the waveform composition.
    val analysis by produceState(MusicLiveState.state.value.current(SystemClock.elapsedRealtime()), owner) {
        owner?.lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                MusicLiveState.state.map { it.copy(frame = GlyphFrame.Off) }.distinctUntilChanged().collectLatest { live ->
                    value = live.current(SystemClock.elapsedRealtime())
                    if (live.available(SystemClock.elapsedRealtime())) {
                        delay((checkNotNull(live.analysis.fftTimestampMs) + MusicLiveSnapshot.FRESH_MS + 1 -
                            SystemClock.elapsedRealtime()).coerceAtLeast(1))
                        value = live.copy(capturing = false, analysis = AudioAnalysisFrame.empty())
                    }
                }
            } finally { value = MusicLiveSnapshot() }
        }
    }
    val live = enabled && analysis.capturing && analysis.analysis.validInput
    val demoLevels = remember(demo) { demo?.let(GlyphGeneratedPatterns::audioBands) }
    val levels = Array(15) { band ->
        // Only visual interpolation; gain, bands, silence and smoothing come from Phase 9C.
        animateFloatAsState(if (live) analysis.analysis.bandLevel(band).toFloat() else demoLevels?.get(band) ?: 0f,
            tween(if (live) 60 else if (demo != null) 0 else 180), label = "Music band $band")
    }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.settingsPreferenceBackground) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Audio preview", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(if (live) "Live" else if (demo != null) "Demo" else "Idle", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            Canvas(Modifier.fillMaxWidth().height(48.dp).semantics {
                contentDescription = if (live) "Live audio frequency bands" else if (demo != null) "Simulated audio waveform" else "Audio frequency bands idle"
            }) {
                val gap = 5.dp.toPx()
                val barWidth = ((size.width - gap * 14) / 15).coerceAtLeast(1f)
                for (band in 0 until 15) {
                    val h = (size.height * levels[band].value).coerceAtLeast(4.dp.toPx()).coerceAtMost(size.height)
                    val corner = minOf(barWidth / 2, h / 2)
                    drawRoundRect(if (live || demo != null) colors.primary else colors.outlineVariant,
                        Offset(band * (barWidth + gap), (size.height - h) / 2), Size(barWidth, h), CornerRadius(corner, corner))
                }
            }
            Text(if (live) "Live frequency bands · global audio mix" else if (demo != null) "Simulated waveform · no live audio"
                else "No live capture · device preview uses a demo",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            MusicAudioSources(owner)
        }
    }
}

@Composable
private fun MusicAudioSources(owner: LifecycleOwner?) {
    val context = LocalContext.current.applicationContext
    val sources by produceState(AudioSourceState(), owner, context) {
        owner?.lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val observer = observeMusicAudioSources(context) { value = it }
            try { awaitCancellation() } finally { observer.close(); value = AudioSourceState() }
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sources.apps.isEmpty()) Text(sources.description,
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        else {
            Text("Active media apps:", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
            for (app in sources.apps) {
                InstalledAppIcon(app.packageName, app.label, 20.dp)
                Text(app.label, Modifier.widthIn(max = 120.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private tailrec fun Context.musicLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.musicLifecycleOwner()
    else -> null
}
