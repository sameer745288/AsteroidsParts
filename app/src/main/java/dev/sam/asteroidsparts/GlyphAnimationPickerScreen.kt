package dev.sam.asteroidsparts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** UI-only reusable picker. No CSV parsing, audio, hardware or ROM writes. */
@Composable
fun GlyphAnimationPickerScreen(
    title: String,
    glyphEnabled: Boolean,
    brightness: Float,
    selectedPattern: String,
    bundledPatterns: List<String>,
    onApply: (String) -> Unit,
    onBack: () -> Unit,
    customPatterns: List<String> = emptyList()
) {
    var draft by rememberSaveable(selectedPattern) { mutableStateOf(selectedPattern) }
    var query by rememberSaveable { mutableStateOf("") }
    var previewPattern by remember { mutableStateOf<String?>(null) }
    var pulseOn by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val bundled = remember(bundledPatterns) {
        bundledPatterns.distinct().sortedBy { it.lowercase() }
    }
    // Custom entries will be supplied with distinct identifiers when import is implemented.
    val custom = remember(customPatterns, bundled) {
        customPatterns.distinct().filterNot { it in bundled }.sortedBy { it.lowercase() }
    }
    val allPatterns = bundled + custom
    val filteredBundled = bundled.filter { it.contains(query.trim(), ignoreCase = true) }
    val filteredCustom = custom.filter { it.contains(query.trim(), ignoreCase = true) }

    fun playOrStop(pattern: String) {
        if (!glyphEnabled || pattern !in allPatterns) return
        previewPattern = if (previewPattern == pattern) null else pattern
        pulseOn = false
    }

    // Intentionally identical visual pulse for every pattern in the UI phase.
    // Actual per-pattern animation will be supplied by the playback engine later.
    LaunchedEffect(previewPattern, glyphEnabled) {
        if (previewPattern == null || !glyphEnabled) {
            pulseOn = false
            previewPattern = null
            return@LaunchedEffect
        }
        repeat(3) {
            pulseOn = true
            delay(280)
            pulseOn = false
            delay(220)
        }
        previewPattern = null
    }

    BackHandler(onBack = onBack)
    SettingsPage(title = title, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                GlyphOptionPreviewCard(
                    illuminated = glyphEnabled && (if (previewPattern != null) pulseOn else draft in allPatterns),
                    brightness = brightness,
                    playing = previewPattern != null,
                    previewEnabled = glyphEnabled && (draft in allPatterns || previewPattern != null),
                    onPreview = {
                        val playing = previewPattern
                        if (playing != null) playOrStop(playing) else playOrStop(draft)
                    }
                )
                Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(previewPattern?.let { "Previewing $it" } ?: draft,
                        style = MaterialTheme.typography.titleLarge)
                    Text("Visual demo · actual pattern playback will be added later",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                // Inline Material search field: no expanded overlay or floating label.
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .semantics { contentDescription = "Search patterns" },
                    placeholder = { Text("Search patterns") },
                    singleLine = true,
                    shape = CircleShape,
                    leadingIcon = {
                        val tint = colors.onSurfaceVariant
                        Canvas(Modifier.size(24.dp)) {
                            val stroke = 2.dp.toPx()
                            drawCircle(tint, radius = size.width * .26f,
                                center = Offset(size.width * .41f, size.height * .41f),
                                style = Stroke(width = stroke))
                            drawLine(tint, Offset(size.width * .61f, size.height * .61f),
                                Offset(size.width * .83f, size.height * .83f),
                                strokeWidth = stroke, cap = StrokeCap.Round)
                        }
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" },
                                modifier = Modifier.semantics { contentDescription = "Clear search" }) {
                                val tint = colors.onSurfaceVariant
                                Canvas(Modifier.size(24.dp)) {
                                    val stroke = 2.dp.toPx()
                                    drawLine(tint, Offset(size.width * .27f, size.height * .27f),
                                        Offset(size.width * .73f, size.height * .73f), stroke, StrokeCap.Round)
                                    drawLine(tint, Offset(size.width * .73f, size.height * .27f),
                                        Offset(size.width * .27f, size.height * .73f), stroke, StrokeCap.Round)
                                }
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        errorIndicatorColor = Color.Transparent
                    )
                )
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (filteredBundled.isNotEmpty()) {
                        SettingsGroup(title = "Built-in patterns") {
                            filteredBundled.forEachIndexed { index, name ->
                                GlyphPatternRow(
                                    name = name, selected = draft == name,
                                    index = index, count = filteredBundled.size,
                                    onSelect = {
                                        draft = name
                                        previewPattern = null
                                        pulseOn = false
                                    }
                                )
                            }
                        }
                    }
                    if (filteredCustom.isNotEmpty()) {
                        SettingsGroup(title = "Custom patterns") {
                            filteredCustom.forEachIndexed { index, name ->
                                GlyphPatternRow(
                                    name = name, selected = draft == name,
                                    index = index, count = filteredCustom.size,
                                    onSelect = {
                                        draft = name
                                        previewPattern = null
                                        pulseOn = false
                                    }
                                )
                            }
                        }
                    }
                }
                if (allPatterns.isEmpty()) {
                    Text("No patterns found. Check the bundled CSV assets in assets/glyph.",
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp))
                } else if (filteredBundled.isEmpty() && filteredCustom.isEmpty()) {
                    Text("No matching patterns", color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp))
                }
                if (custom.isEmpty() && query.isBlank()) {
                    SettingsGroup(title = "Custom patterns") {
                        Surface(Modifier.fillMaxWidth(), shape = preferenceShape(0, 1),
                            color = colors.surfaceContainerHigh) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("No custom patterns", style = MaterialTheme.typography.titleMedium)
                                Text("CSV importing will be added after the UI is complete.",
                                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Surface(color = colors.surface, tonalElevation = 0.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(onClick = { onApply(draft) }, enabled = draft in allPatterns,
                        modifier = Modifier.weight(1f)) { Text("Apply") }
                }
            }
        }
    }
}

@Composable
private fun GlyphPatternRow(
    name: String,
    selected: Boolean,
    index: Int,
    count: Int,
    onSelect: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = preferenceShape(index, count),
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 64.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RadioButton(selected = selected, onClick = null)
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
    }
}
