package dev.sam.asteroidsparts.features.glyph.charging

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.glyphGeneratedPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.indicatorPreviewLevels
import kotlin.math.roundToInt
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSearchBackground
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

// UI samples only. Actual media app discovery will be added during ROM integration.
private val progressDemoApps = listOf("Apple Music", "Pocket Casts", "Spotify", "VLC", "YouTube", "YouTube Music")

/** Legacy combined route; shared settings and foreground indicator previews. */
@Composable
internal fun ChargingProgressScreen(
    settings: GlyphSettings,
    repository: GlyphSettingsRepository,
    onBack: () -> Unit
) {
    val glyphEnabled = settings.enabled
    val brightness = settings.brightness
    val batteryLevel = settings.chargingEnabled
    val glyphProgress = settings.progressEnabled
    val mediaProgress = settings.mediaProgressEnabled
    var mediaApps by rememberGlyphState("ChargingProgressScreen/mediaApps") { mutableStateOf(arrayListOf<String>()) }
    val navigation = LocalGlyphNavigation.current
    val pickingApps = navigation.has("legacy-media-apps")
    var draftApps by rememberGlyphState("ChargingProgressScreen/draftApps") { mutableStateOf(arrayListOf<String>()) }
    var query by rememberGlyphState("ChargingProgressScreen/query") { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    var previewProgress by remember { mutableStateOf(false) }
    val chargingStrip = settings.chargingStrip
    val strip = if (previewProgress) settings.progressStrip else chargingStrip
    val direction = if (previewProgress) settings.progressDirection else settings.chargingDirection
    var requestedDirection by remember { mutableStateOf<Pair<Boolean, GlyphFillDirection>?>(null) }
    var requestedStrip by remember { mutableStateOf<Pair<Boolean, GlyphStrip>?>(null) }
    // Wait for the committed selection before starting physical playback.
    LaunchedEffect(chargingStrip, settings.progressStrip, requestedStrip) {
        requestedStrip?.let { (forProgress, selected) ->
            val saved = if (forProgress) settings.progressStrip else chargingStrip
            if (saved == selected) {
                previewProgress = forProgress
                requestedStrip = null
                playing = true
            }
        }
    }
    LaunchedEffect(settings.chargingDirection, settings.progressDirection, requestedDirection) {
        requestedDirection?.let { (forProgress, selected) ->
            val saved = if (forProgress) settings.progressDirection else settings.chargingDirection
            if (saved == selected) {
                requestedDirection = null
                previewProgress = forProgress
                playing = true
            }
        }
    }
    val animation = remember(strip, direction) { GlyphGeneratedPatterns.progress(strip, direction) }
    val frame = glyphGeneratedPreviewFrame(playing, glyphEnabled && !pickingApps, brightness, animation) { playing = false }
    val idleFrame = GlyphGeneratedPatterns.level(strip, if (glyphEnabled && (batteryLevel || glyphProgress)) 0.6f else 0f, direction)
    val demoLevel = ((frame ?: idleFrame).let { strip.fraction(it) } * 100).roundToInt()
    val colors = MaterialTheme.colorScheme

    if (pickingApps) {
        ProgressMediaAppPicker(
            query = query,
            onQueryChange = { query = it },
            selected = draftApps,
            onToggle = { app, checked ->
                draftApps = ArrayList(draftApps).apply {
                    if (checked && app !in this) add(app) else if (!checked) remove(app)
                }
            },
            onClear = { draftApps = arrayListOf() },
            onDone = { mediaApps = ArrayList(draftApps.sorted()); navigation.close() },
            onBack = { navigation.close() }
        )
        return
    }

    SettingsPage(title = "Charging & progress", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlyphOptionPreviewCard(
                    illuminated = glyphEnabled && (playing || batteryLevel || glyphProgress),
                    brightness = brightness,
                    playing = playing,
                    previewEnabled = glyphEnabled,
                    onPreview = { playing = !playing },
                    levels = (frame ?: idleFrame).indicatorPreviewLevels(brightness)
                )
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Progress preview", style = MaterialTheme.typography.titleMedium)
                        Text("$demoLevel%", style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant)
                    }
                    LinearProgressIndicator(progress = { demoLevel / 100f },
                        modifier = Modifier.fillMaxWidth())
                    Text(if (previewProgress) "Sample Glyph progress" else "Sample battery level", style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
            }

            SettingsGroup(title = "Charging") {
                SwitchPreference(title = "Battery level",
                    summary = "Show battery level when plugging in",
                    checked = batteryLevel, enabled = glyphEnabled,
                    index = 0, count = 3, onCheckedChange = { value -> repository.submit { it.copy(chargingEnabled = value) } })
                ChargingStripPreference(chargingStrip, glyphEnabled) { selected ->
                    playing = false
                    requestedDirection = null
                    requestedStrip = false to selected
                    repository.submit { it.copy(chargingStrip = selected) }
                }
                GlyphDirectionPreference(settings.chargingDirection, glyphEnabled, index = 2, count = 3) { selected ->
                    playing = false
                    requestedStrip = null
                    requestedDirection = false to selected
                    repository.submit { it.copy(chargingDirection = selected) }
                }
            }
            SettingsGroup(title = "Progress") {
                SwitchPreference(title = "Glyph progress",
                    summary = "Show progress from supported notifications",
                    checked = glyphProgress, enabled = glyphEnabled,
                    index = 0, count = 5, onCheckedChange = { value -> repository.submit { it.copy(progressEnabled = value) } })
                SwitchPreference(title = "Media progress",
                    summary = "Show progress bar when media is playing",
                    checked = mediaProgress, enabled = glyphEnabled && glyphProgress,
                    index = 1, count = 5, onCheckedChange = { value -> repository.submit { it.copy(mediaProgressEnabled = value) } })
                GlyphStripPreference("Progress light location", settings.progressStrip, glyphEnabled, index = 2, count = 5) { selected ->
                    playing = false
                    requestedDirection = null
                    requestedStrip = true to selected
                    repository.submit { it.copy(progressStrip = selected) }
                }
                GlyphDirectionPreference(settings.progressDirection, glyphEnabled, index = 3, count = 5) { selected ->
                    playing = false
                    requestedStrip = null
                    requestedDirection = true to selected
                    repository.submit { it.copy(progressDirection = selected) }
                }
                // Keep application selection independently available.
                Surface(Modifier.fillMaxWidth(), shape = preferenceShape(4, 5),
                    color = colors.settingsPreferenceBackground) {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        playing = false
                        draftApps = ArrayList(mediaApps)
                        query = ""
                        navigation.open("legacy-media-apps")
                    }.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Media applications", style = MaterialTheme.typography.titleMedium)
                            Text(when (mediaApps.size) {
                                0 -> "Choose apps to be used for media progress"
                                1 -> "1 application selected"
                                else -> "${mediaApps.size} applications selected"
                            }, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        SettingsArrow()
                    }
                }
            }
            Text(when {
                !glyphEnabled -> "Turn on Glyph lights to use charging and progress indicators."
                !glyphProgress -> "Enable Glyph progress to use media progress."
                else -> "Media progress uses the applications you select above."
            }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun ProgressMediaAppPicker(
    query: String,
    onQueryChange: (String) -> Unit,
    selected: List<String>,
    onToggle: (String, Boolean) -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val matches = remember(query) { progressDemoApps.filter { it.contains(query.trim(), ignoreCase = true) } }

    SettingsPage(title = "Media applications", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TextField(value = query, onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .semantics { contentDescription = "Search apps" },
                placeholder = { Text("Search apps") }, singleLine = true, shape = CircleShape,
                leadingIcon = {
                    Canvas(Modifier.size(24.dp)) {
                        val stroke = 2.dp.toPx()
                        drawCircle(colors.onSurfaceVariant, radius = size.width * .26f,
                            center = Offset(size.width * .41f, size.height * .41f), style = Stroke(stroke))
                        drawLine(colors.onSurfaceVariant, Offset(size.width * .61f, size.height * .61f),
                            Offset(size.width * .83f, size.height * .83f), stroke, StrokeCap.Round)
                    }
                },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { onQueryChange("") }, modifier = Modifier.semantics {
                        contentDescription = "Clear search"
                    }) { Text("×") } }
                } else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                colors = TextFieldDefaults.colors(focusedContainerColor = colors.settingsSearchBackground,
                    unfocusedContainerColor = colors.settingsSearchBackground, focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
                    errorIndicatorColor = Color.Transparent))
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${selected.size} selected", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                TextButton(onClick = onClear, enabled = selected.isNotEmpty()) { Text("Clear all") }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (matches.isEmpty()) {
                    item { Text("No matching applications", Modifier.padding(16.dp), color = colors.onSurfaceVariant) }
                }
                itemsIndexed(matches, key = { _, app -> app }) { index, app ->
                    val checked = app in selected
                    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, matches.size),
                        color = if (checked) colors.primaryContainer else colors.settingsPreferenceBackground,
                        contentColor = if (checked) colors.onPrimaryContainer else colors.onSurface) {
                        Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                            onValueChange = { onToggle(app, it) }).heightIn(min = 68.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Surface(shape = CircleShape, color = colors.secondaryContainer,
                                contentColor = colors.onSecondaryContainer) {
                                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                    Text(app.take(1), style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            Text(app, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Checkbox(checked = checked, onCheckedChange = null)
                        }
                    }
                }
                item {
                    Text("Sample applications for UI testing.", Modifier.padding(12.dp),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = onDone, modifier = Modifier.weight(1f)) { Text("Done") }
            }
        }
    }
}
