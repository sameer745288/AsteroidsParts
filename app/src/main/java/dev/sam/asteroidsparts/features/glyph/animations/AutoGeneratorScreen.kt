package dev.sam.asteroidsparts.features.glyph.animations

import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import androidx.lifecycle.ViewModelProvider
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.engine.glyphAudioPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.preferenceShape

@Composable
fun AutoGeneratorScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val model = remember(context) { ViewModelProvider(checkNotNull(context.previewActivity()))[GeneratorModel::class.java] }
    val source = model.source
    val customName = model.name
    val mode = model.mode
    val generatorModes = GeneratorMode.entries
    val clip = model.clip
    val generated = clip?.previewAudio != null
    val generating = model.busy
    val progress by model.progress.collectAsState()
    var playing by remember { mutableStateOf(false) }
    var removal by remember { mutableStateOf<String?>(null) }
    val policy by remember(context) { GlyphController.get(context).policy }.collectAsState()
    val visualOnly = !glyphEnabled || policy !is GlyphRuntimePolicy.Allowed
    val frame = key(playing, clip) {
        clip?.let {
            // Keep a visual-only preview visual if a restriction lifts during playback.
            val screenOnly = remember { visualOnly }
            it.previewAudio?.let { audio ->
                glyphAudioPreviewFrame(playing, it.animation, audio, visualOnly = screenOnly) { playing = false }
            }
        }
    }
    fun invalidateResult() {
        playing = false
        model.reset()
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) {
            playing = false
            model.select(it)
        }
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), model::export)

    val sourceLabel = when (source) {
        1 -> "Current notification sound"
        2 -> customName
        else -> "Current ringtone"
    }
    val canGenerate = !generating && (source != 2 || customName.isNotBlank())

    SettingsPage(title = "Auto Generator", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Local audio · Up to 30 seconds and 32 MiB · Mono or stereo, 8–96 kHz",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp))

            GlyphOptionPreviewCard(
                illuminated = frame != null,
                levels = frame?.toPreviewLevels(brightness),
                brightness = brightness,
                playing = playing,
                previewEnabled = generated && !generating,
                onPreview = { playing = !playing }
            )

            SettingsGroup(title = "Audio source") {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    GeneratorChoice("Current ringtone", "Use the system ringtone", source == 0,
                        !generating, 0, 3) { if (source != 0) { model.source = 0; invalidateResult() } }
                    GeneratorChoice("Current notification sound", "Use the system notification tone", source == 1,
                        !generating, 1, 3) { if (source != 1) { model.source = 1; invalidateResult() } }
                    GeneratorChoice("Choose audio file", customName.ifBlank { "Select an audio file from your device" },
                        source == 2, !generating, 2, 3) {
                        audioPicker.launch(arrayOf("audio/*", "application/ogg"))
                    }
                }
            }

            SettingsGroup(title = "Generation mode") {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    generatorModes.forEachIndexed { index, item ->
                        GeneratorChoice(item.title, item.description, mode == index,
                            !generating, index, generatorModes.size) {
                            if (mode != index) { model.mode = index; invalidateResult() }
                        }
                    }
                }
            }

            SettingsGroup(title = "Animation style") {
                MusicAnimationStyle.entries.forEachIndexed { index, item ->
                    GeneratorChoice(item.label, item.description, model.style == item, !generating, index, 2) {
                        if (model.style != item) {
                            invalidateResult()
                            model.style = item
                        }
                    }
                }
            }
            Button(onClick = { playing = false; model.generate() }, enabled = canGenerate,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (generating) "Working…" else if (generated) "Generate again" else "Generate")
            }
            if (generating && progress >= 0f) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("Analyzing and generating · ${(progress * 100).toInt()}%")
            } else if (model.status.isNotBlank()) Text(model.status)
            if (generating) TextButton(onClick = model::cancel) { Text("Cancel") }

            if (clip != null) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Animation ready", style = MaterialTheme.typography.titleLarge)
                        Text("$sourceLabel · ${generatorModes[mode].title}")
                        Text(clip.metadata)
                        Text("${clip.animation.frameCount} frames · 60 FPS")
                        model.saved?.let { Text(it) }
                    }
                }
            }
            val available = generated && !generating
            SettingsGroup(title = "Output") {
                GeneratorAction(if (playing) "Stop preview" else "Play preview",
                    if (visualOnly) "Audio and screen preview" else "Audio and synchronized Glyph preview", available, 0, 5) { playing = !playing }
                GeneratorAction("Save animation", "Keep in custom patterns", available && model.saved == null, 1, 5) {
                    playing = false
                    model.save()
                }
                GeneratorAction("Set call animation", "Save and use instead of embedded sync · Forward",
                    available, 2, 5) { playing = false; model.save(true) }
                GeneratorAction("Set notification animation", "Save and use with sync off · Forward",
                    available, 3, 5) { playing = false; model.save(false) }
                GeneratorAction("Export CSV", "Choose a destination", available, 4, 5) {
                    playing = false
                    model.prepareExport()
                    exportPicker.launch("Glyph.csv")
                }
            }
            if (model.library.isNotEmpty()) SettingsGroup(title = "Saved animations") {
                model.library.forEachIndexed { index, id ->
                    GeneratorAction(id, "Remove animation", !generating, index, model.library.size) { playing = false; removal = id }
                }
            }
        }
    }
    removal?.let { id ->
        AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
            onDismissRequest = { removal = null }, title = { Text("Remove animation?") },
            text = { Text("$id will be removed. Its assignments will revert to defaults.") },
            dismissButton = { TextButton(onClick = { removal = null }) { Text("Cancel") } },
            confirmButton = { TextButton(onClick = { removal = null; model.remove(id) }) { Text("Remove") } })
    }
}

@Composable
private fun GeneratorChoice(
    title: String, summary: String, selected: Boolean, enabled: Boolean,
    index: Int, count: Int, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = preferenceShape(index, count),
        color = if (selected) colors.secondaryContainer else colors.settingsPreferenceBackground,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface) {
        Row(Modifier.fillMaxWidth().selectable(selected = selected, enabled = enabled,
            role = Role.RadioButton, onClick = onClick).heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium,
                    color = LocalContentColor.current.copy(alpha = if (enabled) 1f else .38f))
                Text(summary, style = MaterialTheme.typography.bodyMedium,
                    color = LocalContentColor.current.copy(alpha = if (enabled) .78f else .38f))
            }
        }
    }
}

@Composable
private fun GeneratorAction(title: String, summary: String, enabled: Boolean,
                            index: Int, count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = preferenceShape(index, count),
        color = colors.settingsPreferenceBackground) {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface.copy(alpha = if (enabled) 1f else .38f))
                Text(summary, style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else .38f))
            }
            SettingsArrow()
        }
    }
}
