package dev.sam.asteroidsparts.features.glyph.audio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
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

/** Durable music intent and the existing device/waveform design with live/demo presentation. */
@Composable
internal fun MusicAudioScreen(
    settings: GlyphSettings,
    repository: GlyphSettingsRepository,
    onBack: () -> Unit
) {
    val glyphEnabled = settings.enabled
    val brightness = settings.brightness
    val visualizerEnabled = settings.musicVisualizerEnabled
    val mode = settings.musicVisualizerMode.ordinal
    var choosingStyle by rememberSaveable { mutableStateOf(false) }
    var choosingMode by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val modeAvailable = glyphEnabled && visualizerEnabled
    LaunchedEffect(modeAvailable) {
        if (!modeAvailable) { choosingMode = false; choosingStyle = false }
    }

    SettingsPage(title = "Music & audio", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MusicAudioPreview(visualizerEnabled, glyphEnabled, brightness, settings.musicVisualizerMode, settings.musicAnimationStyle)

            SettingsGroup(title = "Music Visualizer") {
                SwitchPreference(
                    title = "Music Visualizer",
                    summary = "Synchronize Glyph lights with music",
                    checked = visualizerEnabled,
                    enabled = glyphEnabled,
                    index = 0, count = 3,
                    onCheckedChange = { value -> repository.submit { it.copy(musicVisualizerEnabled = value) } }
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = preferenceShape(1, 3),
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
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = preferenceShape(2, 3),
                    color = colors.settingsPreferenceBackground
                ) {
                    Row(Modifier.fillMaxWidth()
                        .clickable(enabled = modeAvailable, role = Role.Button) { choosingStyle = true }
                        .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val alpha = if (modeAvailable) 1f else .38f
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Animation style", style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface.copy(alpha = alpha))
                            Text(settings.musicAnimationStyle.label, style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant.copy(alpha = alpha))
                            Text(settings.musicAnimationStyle.description, style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant.copy(alpha = alpha))
                        }
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant.copy(alpha = alpha)) {
                            SettingsArrow()
                        }
                    }
                }
            }
            dev.sam.asteroidsparts.features.glyph.runtime.RuntimeMusicControls()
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

    if (choosingStyle && modeAvailable) {
        AlertDialog(containerColor = colors.settingsDialogBackground,
            onDismissRequest = { choosingStyle = false },
            title = { Text("Animation style") },
            text = {
                Column(Modifier.selectableGroup()) {
                    MusicAnimationStyle.entries.forEach { style ->
                        Row(Modifier.fillMaxWidth().selectable(
                            selected = settings.musicAnimationStyle == style,
                            role = Role.RadioButton,
                            onClick = {
                                repository.submit { it.copy(musicAnimationStyle = style) }
                                choosingStyle = false
                            }).heightIn(min = 64.dp).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RadioButton(selected = settings.musicAnimationStyle == style, onClick = null)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(style.label, style = MaterialTheme.typography.bodyLarge)
                                Text(style.description, style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingStyle = false }) { Text("Cancel") } })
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
                                onClick = {
                                    repository.submit { it.copy(musicVisualizerMode = MusicVisualizationMode.entries[index]) }
                                    choosingMode = false
                                }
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
