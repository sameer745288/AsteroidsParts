package dev.sam.asteroidsparts.features.glyph.audio

import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.core.animate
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.calls.InstalledAppIcon
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.glyphGeneratedPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

/** One visible-screen analysis subscription, separate from explicitly playing phone frames.
 * Capture and physical rendering remain owned by the shared music monitor.
 */
@Composable
internal fun MusicAudioPreview(enabled: Boolean, glyphEnabled: Boolean, brightness: Float,
    mode: MusicVisualizationMode, style: MusicAnimationStyle,
) {
    val context = LocalContext.current
    val owner = remember(context) { context.musicLifecycleOwner() }
    val scope = rememberCoroutineScope()
    val analysis = rememberMusicAnalysis(MusicLiveState.state)
    val status by rememberMusicUiStatus(owner, analysis)
    var playing by remember { mutableStateOf(false) }
    val demoFrames = remember(mode, style) { MutableStateFlow<GlyphFrame?>(null) }
    val latestStop by rememberUpdatedState({ playing = false })
    val loader = remember(scope) {
        MusicDemoLoader(scope, onFailure = { error ->
            Log.w("GlyphCardPreview", "Demo generation failed", error)
            Toast.makeText(context, "Unable to play Glyph preview", Toast.LENGTH_SHORT).show()
            latestStop()
        })
    }
    DisposableEffect(owner, loader) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_DESTROY) {
                loader.request(null)
                latestStop()
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer); loader.close() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MusicDevicePreview(playing, { playing = !playing }, { playing = false },
            enabled, glyphEnabled, brightness, mode, style, owner, status, loader, demoFrames)
        MusicFrequencyPreview(enabled, owner, analysis, status, demoFrames)
    }
}

@Composable
internal fun rememberMusicAnalysis(source: Flow<MusicLiveSnapshot>): Flow<MusicLiveSnapshot> {
    val scope = rememberCoroutineScope()
    return remember(source, scope) {
        source.musicUiAnalysis(SystemClock::elapsedRealtime)
            .shareIn(scope, SharingStarted.WhileSubscribed(0, 0), replay = 1)
    }
}

/** Lifecycle reset is explicit so a hidden screen cannot retain a stale live presentation. */
@Composable
internal fun rememberMusicUiStatus(owner: LifecycleOwner?, analysis: Flow<MusicLiveSnapshot>): State<MusicUiStatus> =
    produceState(MusicUiStatus(), owner, analysis) {
        owner?.lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                analysis.map { it.uiStatus(SystemClock.elapsedRealtime()) }.distinctUntilChanged()
                    .collect { value = it }
            } finally { value = MusicUiStatus() }
        }
    }

@Composable
internal fun rememberMusicPhoneFrame(owner: LifecycleOwner?, source: Flow<MusicLiveSnapshot>,
    mode: MusicVisualizationMode, style: MusicAnimationStyle, epoch: Long,
): State<GlyphFrame> = key(owner, source, mode, style, epoch) {
    // produceState retains its State across input changes unless the composition is keyed.
    produceState(GlyphFrame.Off) {
        owner?.lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                source.musicUiFrames(mode, style, epoch, SystemClock::elapsedRealtime).collect { value = it }
            } finally { value = GlyphFrame.Off }
        }
    }
}

@Composable
private fun MusicDevicePreview(
    playing: Boolean, toggle: () -> Unit, stop: () -> Unit,
    enabled: Boolean, glyphEnabled: Boolean, brightness: Float, mode: MusicVisualizationMode,
    style: MusicAnimationStyle, owner: LifecycleOwner?, status: MusicUiStatus,
    loader: MusicDemoLoader, demoFrames: MutableStateFlow<GlyphFrame?>,
) {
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
    LaunchedEffect(playing, enabled, glyphEnabled, allowed, status) {
        kind = selection.select(playing, glyphEnabled && allowed, status.available && enabled,
            SystemClock.elapsedRealtime())
        if (kind == MusicPreviewSelection.Kind.WAITING) {
            val at = checkNotNull(selection.fallbackAt())
            delay((at - SystemClock.elapsedRealtime()).coerceAtLeast(1))
            kind = selection.select(playing, glyphEnabled && allowed, status.available && enabled,
                SystemClock.elapsedRealtime())
        }
    }
    val live = enabled && status.available
    val needDemo = playing && glyphEnabled && allowed && !live && kind == MusicPreviewSelection.Kind.DEMO
    LaunchedEffect(needDemo, mode, style, loader) {
        loader.request(if (needDemo) MusicDemoKey(mode, style) else null)
    }
    val generated by loader.state.collectAsState()
    val readyDemo = generated?.takeIf { needDemo && it.key == MusicDemoKey(mode, style) }?.animation
    val frame = when {
        playing && glyphEnabled && allowed && live && kind == MusicPreviewSelection.Kind.LIVE &&
            status.mode == mode && status.style == style -> {
            rememberMusicPhoneFrame(owner, MusicLiveState.state, mode, style, status.epoch)
        }
        readyDemo != null -> rememberDemoFrame(readyDemo, brightness,
            selection.visualOnlyDemo(status.monitorRunning), stop, demoFrames)
        else -> null
    }
    // Keep the original Android View and its cached artwork mounted across Play/Stop.
    val off = remember(brightness) { GlyphFrame.Off.toPreviewLevels(brightness) }
    val levels = remember(frame, brightness) { { frame?.value?.toPreviewLevels(brightness) ?: off } }
    GlyphOptionPreviewCard(illuminated = playing && glyphEnabled, brightness = brightness,
        playing = playing, previewEnabled = glyphEnabled, onPreview = toggle, levelsProvider = levels)
}

@Composable
private fun rememberDemoFrame(animation: GlyphAnimation, brightness: Float,
    visualOnly: Boolean, stop: () -> Unit, demoFrames: MutableStateFlow<GlyphFrame?>,
): State<GlyphFrame?> {
    val frame = glyphGeneratedPreviewFrame(true, true, brightness, animation,
        visualOnly = visualOnly, onFinished = stop)
    SideEffect { demoFrames.value = frame }
    DisposableEffect(demoFrames) { onDispose { demoFrames.value = null } }
    return rememberUpdatedState(frame)
}

/** Static labels/source icons do not observe every analysis or demo frame. */
@Composable
private fun MusicFrequencyPreview(enabled: Boolean, owner: LifecycleOwner?, analysis: Flow<MusicLiveSnapshot>,
    status: MusicUiStatus, demoFrames: StateFlow<GlyphFrame?>,
) {
    val demoActive by produceState(false, owner, demoFrames) {
        owner?.lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try { demoFrames.map { it != null }.distinctUntilChanged().collect { value = it } }
            finally { value = false }
        }
    }
    val live = enabled && status.available
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.settingsPreferenceBackground) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Audio preview", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(if (live) "Live" else if (demoActive) "Demo" else "Idle", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            MusicFrequencyBands(enabled, owner, analysis, demoFrames, live, demoActive)
            Text(if (live) "Live frequency bands · global audio mix" else if (demoActive) "Simulated waveform · no live audio"
                else "No live capture · device preview uses a demo",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            MusicAudioSources(owner)
        }
    }
}

/** The bars share a time base. Retarget from the last displayed levels and read them
 * only during drawing. A repeated target (including captured silence) needs no tween.
 */
@Composable
internal fun rememberMusicBandLevels(enabled: Boolean, owner: LifecycleOwner?,
    analysis: Flow<MusicLiveSnapshot>, demoFrames: StateFlow<GlyphFrame?>,
): State<FloatArray> = produceState(FloatArray(15), enabled, owner, analysis, demoFrames) {
    owner?.lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        try {
            combine(analysis, demoFrames) { processed, demo ->
                when {
                    enabled && processed.capturing && processed.analysis.validInput ->
                        FloatArray(15) { processed.analysis.bandLevel(it).toFloat() } to 60
                    demo != null -> GlyphGeneratedPatterns.audioBands(demo).toFloatArray() to 0
                    else -> FloatArray(15) to 180
                }
            }.distinctUntilChanged { a, b -> a.second == b.second && a.first.contentEquals(b.first) }
                .collectLatest { (target, duration) ->
                    val start = value
                    if (start.contentEquals(target)) return@collectLatest
                    if (duration == 0) {
                        value = target
                    } else {
                        animate(0f, 1f, animationSpec = tween(duration)) { fraction, _ ->
                            value = if (fraction == 1f) target else FloatArray(15) { i ->
                                start[i] + (target[i] - start[i]) * fraction
                            }
                        }
                    }
                }
        } finally { value = FloatArray(15) }
    }
}

@Composable
private fun MusicFrequencyBands(enabled: Boolean, owner: LifecycleOwner?, analysis: Flow<MusicLiveSnapshot>,
    demoFrames: StateFlow<GlyphFrame?>, live: Boolean, demoActive: Boolean,
) {
    val levels by rememberMusicBandLevels(enabled, owner, analysis, demoFrames)
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(48.dp).graphicsLayer().semantics {
        contentDescription = if (live) "Live audio frequency bands" else if (demoActive) "Simulated audio waveform" else "Audio frequency bands idle"
    }) {
        val bands = levels
        val gap = 5.dp.toPx()
        val minHeight = 4.dp.toPx()
        val barWidth = ((size.width - gap * 14) / 15).coerceAtLeast(1f)
        for (band in 0 until 15) {
            val h = (size.height * bands[band]).coerceAtLeast(minHeight).coerceAtMost(size.height)
            val corner = minOf(barWidth / 2, h / 2)
            drawRoundRect(if (live || demoActive) colors.primary else colors.outlineVariant,
                Offset(band * (barWidth + gap), (size.height - h) / 2), Size(barWidth, h), CornerRadius(corner, corner))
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
