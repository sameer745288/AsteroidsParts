package dev.sam.asteroidsparts.features.glyph.audio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

private val visualizerModes = listOf(
    "Beat trigger",
    "Band intensity",
    "Band intensity (inverted)"
)

/** UI prototype: no microphone, audio capture, service or physical Glyph access. */
@Composable
fun MusicAudioScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    onBack: () -> Unit
) {
    var visualizerEnabled by rememberGlyphState("MusicAudioScreen/visualizerEnabled") { mutableStateOf(false) }
    var volumeEnabled by rememberGlyphState("MusicAudioScreen/volumeEnabled") { mutableStateOf(false) }
    var mode by rememberGlyphState("MusicAudioScreen/mode") { mutableIntStateOf(0) }
    var choosingMode by rememberSaveable { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var frame by remember { mutableIntStateOf(0) }
    val colors = MaterialTheme.colorScheme
    val modeAvailable = glyphEnabled && visualizerEnabled

    LaunchedEffect(playing, glyphEnabled, mode) {
        frame = 0
        if (!playing || !glyphEnabled) {
            playing = false
            return@LaunchedEffect
        }
        // Deterministic, silent demo. These values are not audio samples.
        repeat(120) {
            frame = it
            delay(70)
        }
        playing = false
    }
    LaunchedEffect(modeAvailable) {
        if (!modeAvailable) choosingMode = false
    }

    val bands = remember(frame, mode, playing) {
        List(15) { index ->
            if (!playing) {
                0.12f + 0.20f * abs(sin(index * 0.74)).toFloat()
            } else {
                val wave = (0.5 + 0.5 * sin(frame * 0.31 + index * 0.53)).toFloat()
                val envelope = (0.5 + 0.5 * sin(frame * 0.17 + index * 0.98)).toFloat()
                val beat = (0.5 + 0.5 * sin(frame * PI / 5.0)).toFloat()
                when (mode) {
                    0 -> 0.13f + 0.87f * beat * beat * (0.45f + 0.55f * wave)
                    1 -> 0.10f + 0.90f * wave * envelope
                    else -> 0.10f + 0.90f * (1f - wave * envelope)
                }.coerceIn(0f, 1f)
            }
        }
    }
    val energy = bands.average().toFloat().coerceIn(0f, 1f)
    val demoBrightness = (brightness * energy).coerceIn(0f, 1f)

    SettingsPage(title = "Music & audio", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlyphOptionPreviewCard(
                    illuminated = glyphEnabled && if (playing) energy > 0.26f else visualizerEnabled,
                    brightness = if (playing) demoBrightness else brightness,
                    playing = playing,
                    previewEnabled = glyphEnabled,
                    onPreview = { playing = !playing }
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = colors.settingsPreferenceBackground
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Audio preview", Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium)
                            Text(if (playing) "Playing" else "Demo",
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium)
                        }
                        Canvas(Modifier.fillMaxWidth().height(48.dp).semantics {
                            contentDescription = "Simulated audio waveform"
                        }) {
                            val gap = 5.dp.toPx()
                            val barWidth = ((size.width - gap * (bands.size - 1)) / bands.size)
                                .coerceAtLeast(1f)
                            bands.forEachIndexed { index, amplitude ->
                                val h = (size.height * amplitude).coerceAtLeast(4.dp.toPx())
                                    .coerceAtMost(size.height)
                                val corner = minOf(barWidth / 2f, h / 2f)
                                drawRoundRect(
                                    color = if (playing) colors.primary else colors.outlineVariant,
                                    topLeft = Offset(index * (barWidth + gap), (size.height - h) / 2f),
                                    size = Size(barWidth, h),
                                    cornerRadius = CornerRadius(corner, corner)
                                )
                            }
                        }
                        Text("Simulated waveform · no audio captured",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            SettingsGroup(title = "Music Visualizer") {
                SwitchPreference(
                    title = "Music Visualizer",
                    summary = "Synchronize Glyph lights with music",
                    checked = visualizerEnabled,
                    enabled = glyphEnabled,
                    index = 0, count = 2,
                    onCheckedChange = { visualizerEnabled = it }
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = preferenceShape(1, 2),
                    color = colors.settingsPreferenceBackground
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = modeAvailable, role = Role.Button) { choosingMode = true }
                            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Visualizer mode", style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface.copy(alpha = if (modeAvailable) 1f else .38f))
                            Text(visualizerModes[mode], style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant.copy(alpha = if (modeAvailable) 1f else .38f))
                        }
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant.copy(
                            alpha = if (modeAvailable) 1f else .38f)) { SettingsArrow() }
                    }
                }
            }
            if (!glyphEnabled || !visualizerEnabled) {
                Text(
                    if (!glyphEnabled) "Turn on Glyph lights to use these features."
                    else "Enable Music Visualizer to change the visualization mode.",
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    if (choosingMode && modeAvailable) {
        AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
            onDismissRequest = { choosingMode = false },
            title = { Text("Visualizer mode") },
            text = {
                Column(Modifier.selectableGroup()) {
                    visualizerModes.forEachIndexed { index, label ->
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = mode == index,
                                role = Role.RadioButton,
                                onClick = { mode = index; choosingMode = false }
                            ).heightIn(min = 56.dp).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(selected = mode == index, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingMode = false }) { Text("Cancel") } }
        )
    }
}
