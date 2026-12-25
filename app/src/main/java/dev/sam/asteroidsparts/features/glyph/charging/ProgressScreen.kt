package dev.sam.asteroidsparts.features.glyph.charging

import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import dev.sam.asteroidsparts.features.glyph.notifications.NotificationAppItem
import dev.sam.asteroidsparts.features.glyph.notifications.rememberNotificationApps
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
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.volume.VolumeIndicatorStylePreference
import dev.sam.asteroidsparts.features.glyph.engine.glyphGeneratedPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.OnGlyphPreviewPause
import dev.sam.asteroidsparts.features.glyph.engine.indicatorPreviewLevels
import dev.sam.asteroidsparts.ui.components.SettingsPreference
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

/** Live progress preferences and foreground progress/volume demonstrations. */
@Composable
internal fun ProgressScreen(
    settings: GlyphSettings,
    repository: GlyphSettingsRepository,
    onBack: () -> Unit
) {
    val glyphEnabled = settings.enabled
    val brightness = settings.brightness
    val glyphProgress = settings.progressEnabled
    val mediaProgress = settings.mediaProgressEnabled
    val volumeIndicator = settings.volumeIndicatorEnabled
    val direction = settings.progressDirection
    val mediaApps = settings.mediaProgressApps
    val navigation = LocalGlyphNavigation.current
    val pickingApps = navigation.has("media-apps")
    var draftApps by rememberGlyphState("ProgressScreen/draftApps") { mutableStateOf(arrayListOf<String>()) }
    var query by rememberGlyphState("ProgressScreen/query") { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    var previewVolume by remember { mutableStateOf(false) }
    val progressStrip = settings.progressStrip
    val strip = if (previewVolume) GlyphStrip.RIGHT else progressStrip
    var requestedStrip by remember { mutableStateOf<GlyphStrip?>(null) }
    LaunchedEffect(progressStrip, requestedStrip) {
        if (requestedStrip == progressStrip) {
            requestedStrip = null
            previewVolume = false
            playing = true
        }
    }
    var requestedDirection by remember { mutableStateOf<GlyphFillDirection?>(null) }
    LaunchedEffect(direction, requestedDirection) {
        if (requestedDirection == direction) {
            requestedDirection = null
            previewVolume = false
            playing = true
        }
    }
    OnGlyphPreviewPause {
        requestedStrip = null
        requestedDirection = null
        playing = false
        previewVolume = false
    }
    val animationDirection = if (previewVolume) GlyphFillDirection.FORWARD else direction
    val previewStyle = settings.volumeIndicatorStyle.takeIf { previewVolume }
    val animation = remember(strip, previewVolume, animationDirection, previewStyle) {
        if (previewVolume) GlyphGeneratedPatterns.volume(strip, settings.volumeIndicatorStyle)
        else GlyphGeneratedPatterns.progress(strip, animationDirection)
    }
    val frame = glyphGeneratedPreviewFrame(playing, glyphEnabled && !pickingApps, brightness, animation) {
        playing = false
        previewVolume = false
    }
    val idleFraction = if (glyphEnabled && (glyphProgress || volumeIndicator)) 0.6f else 0f
    val idleFrame = if (glyphProgress) GlyphGeneratedPatterns.indicatorLevel(progressStrip, idleFraction, direction)
        else settings.volumeIndicatorStyle.frame(GlyphStrip.RIGHT, idleFraction)
    val demoLevel = if (previewVolume) null else frame?.let { (strip.fraction(it) * 100).roundToInt() }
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
            onDone = {
                val selected = draftApps.toSet()
                repository.submit { it.copy(mediaProgressApps = selected) }
                navigation.close()
            },
            onBack = { navigation.close() }
        )
        return
    }

    SettingsPage(title = "Progress", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GlyphOptionPreviewCard(
                illuminated = glyphEnabled && (playing || glyphProgress || volumeIndicator),
                brightness = brightness,
                playing = playing,
                previewEnabled = glyphEnabled,
                onPreview = {
                    if (playing) { playing = false; previewVolume = false } else { previewVolume = false; playing = true }
                },
                levels = (frame ?: idleFrame).indicatorPreviewLevels(brightness)
            )

            if (demoLevel != null) {
                Text("Sample level · $demoLevel%", style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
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
                GlyphStripPreference("Progress light location", progressStrip, glyphEnabled, index = 2, count = 5) { selected ->
                    playing = false
                    previewVolume = false
                    requestedDirection = null
                    requestedStrip = selected
                    repository.submit { it.copy(progressStrip = selected) }
                }
                GlyphDirectionPreference(direction, glyphEnabled, index = 3, count = 5) { selected ->
                    requestedStrip = null
                    playing = false
                    previewVolume = false
                    requestedDirection = selected
                    repository.submit { it.copy(progressDirection = selected) }
                }
                // Keep application selection independently available.
                Surface(Modifier.fillMaxWidth(), shape = preferenceShape(4, 5),
                    color = colors.settingsPreferenceBackground) {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        playing = false
                        draftApps = ArrayList(mediaApps)
                        query = ""
                        navigation.open("media-apps")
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
            SettingsGroup(title = "Volume") {
                SwitchPreference(
                    title = "Volume indicator",
                    summary = "Show volume level when adjusting",
                    checked = volumeIndicator,
                    enabled = glyphEnabled,
                    index = 0, count = 3,
                    onCheckedChange = { value -> repository.submit { it.copy(volumeIndicatorEnabled = value) } }
                )
                VolumeIndicatorStylePreference(settings.volumeIndicatorStyle, glyphEnabled && volumeIndicator) { selected ->
                    repository.submit { it.copy(volumeIndicatorStyle = selected) }
                }
                SettingsPreference(
                    title = "Preview volume indicator",
                    summary = if (playing && previewVolume) "Tap to stop" else "See the lights rise and fall",
                    index = 2, count = 3, enabled = glyphEnabled,
                    onClick = {
                        if (playing && previewVolume) { playing = false; previewVolume = false }
                        else { previewVolume = true; playing = true }
                    }
                )
            }
            Text(when {
                !glyphEnabled -> "Turn on Glyph lights to use progress and volume indicators."
                !glyphProgress -> "Enable Glyph progress to use media progress. Volume indicator works independently."
                else -> "Media progress uses the applications you select above. Volume indicator works independently."
            }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
internal fun ProgressMediaAppPicker(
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
    val apps by rememberNotificationApps()
    val matches = remember(apps, selected, query) {
        val available = apps.orEmpty().associateBy { it.packageName }
        (available + selected.filterNot { it in available }.associateWith { NotificationAppItem(it, it, null) })
            .values.filter { it.label.contains(query.trim(), ignoreCase = true) ||
                it.packageName.contains(query.trim(), ignoreCase = true) }
            .sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))
    }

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
                    item { Text(if (apps == null) "Loading applications…" else "No matching applications", Modifier.padding(16.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                }
                itemsIndexed(matches, key = { _, app -> app.packageName }) { index, app ->
                    val checked = app.packageName in selected
                    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, matches.size),
                        color = if (checked) colors.primaryContainer else colors.settingsPreferenceBackground,
                        contentColor = if (checked) colors.onPrimaryContainer else colors.onSurface) {
                        Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                            onValueChange = { onToggle(app.packageName, it) }).heightIn(min = 68.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            val icon = app.icon
                            if (icon != null) {
                                Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(40.dp))
                            } else {
                                Surface(shape = CircleShape, color = colors.secondaryContainer,
                                    contentColor = colors.onSecondaryContainer) {
                                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                        Text(app.label.take(1), style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleMedium)
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall,
                                    color = if (checked) colors.onPrimaryContainer else colors.onSurfaceVariant)
                            }
                            Checkbox(checked = checked, onCheckedChange = null)
                        }
                    }
                }
                item {
                    Text("Choose apps that show playback progress. If none are selected, media progress stays off.", Modifier.padding(12.dp),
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
