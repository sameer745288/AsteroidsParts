package dev.sam.asteroidsparts.features.glyph.animations

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSearchBackground
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.ui.components.SettingsBackButton
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.preferenceShape

/** UI-only reusable picker. No CSV parsing, audio, hardware or ROM writes. */
@OptIn(ExperimentalMaterial3Api::class)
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

    val listState = rememberLazyListState()
    // Let a vertical drag on the pinned header drive the same list, too.
    // Nested scroll gives the collapsing app bar first access to the gesture.
    val headerScrollState = rememberScrollableState { delta ->
        -listState.dispatchRawDelta(-delta)
    }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        state = rememberTopAppBarState()
    )

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.settingsPageBackground,
        topBar = {
            LargeTopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    SettingsBackButton(onClick = onBack)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.settingsPageBackground,
                    scrolledContainerColor = colors.settingsPageBackground
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
        ) {
            // The preview and search are fixed siblings of the scrolling list.
            // The app bar still collapses through the LazyColumn's nested scroll.
            Column(
                modifier = Modifier.fillMaxWidth().background(colors.settingsPageBackground)
                    .scrollable(headerScrollState, Orientation.Vertical)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Temporarily reserve the space for search results when typing.
                if (!imeVisible) {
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
                        focusedContainerColor = colors.settingsSearchBackground,
                        unfocusedContainerColor = colors.settingsSearchBackground,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        errorIndicatorColor = Color.Transparent
                    )
                )
            }

            // This is the only scrolling content below the fixed header.
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().selectableGroup(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp)
            ) {
                if (filteredBundled.isNotEmpty()) {
                    item(key = "bundled-heading") {
                        Text("Built-in patterns", style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp))
                    }
                    items(count = filteredBundled.size, key = { "bundled:" + filteredBundled[it] }) { index ->
                        val name = filteredBundled[index]
                        Box(Modifier.padding(bottom = 2.dp)) {
                            GlyphPatternRow(name = name, selected = draft == name,
                                index = index, count = filteredBundled.size,
                                onSelect = {
                                    draft = name
                                    previewPattern = null
                                    pulseOn = false
                                })
                        }
                    }
                }
                if (filteredCustom.isNotEmpty()) {
                    item(key = "custom-heading") {
                        Text("Custom patterns", style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 12.dp))
                    }
                    items(count = filteredCustom.size, key = { "custom:" + filteredCustom[it] }) { index ->
                        val name = filteredCustom[index]
                        Box(Modifier.padding(bottom = 2.dp)) {
                            GlyphPatternRow(name = name, selected = draft == name,
                                index = index, count = filteredCustom.size,
                                onSelect = {
                                    draft = name
                                    previewPattern = null
                                    pulseOn = false
                                })
                        }
                    }
                }
                if (allPatterns.isEmpty()) {
                    item(key = "no-patterns") {
                        Text("No patterns found. Check the bundled CSV assets in assets/glyph.",
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                } else if (filteredBundled.isEmpty() && filteredCustom.isEmpty()) {
                    item(key = "no-matches") {
                        Text("No matching patterns", color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                }
                if (custom.isEmpty() && query.isBlank()) {
                    item(key = "custom-empty") {
                        Column(Modifier.padding(top = 16.dp)) {
                            SettingsGroup(title = "Custom patterns") {
                                Surface(Modifier.fillMaxWidth(), shape = preferenceShape(0, 1),
                                    color = colors.settingsPreferenceBackground) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("No custom patterns", style = MaterialTheme.typography.titleMedium)
                                        Text("CSV importing will be added after the UI is complete.",
                                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Surface(color = colors.settingsPageBackground, tonalElevation = 0.dp) {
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
        color = if (selected) colors.secondaryContainer else colors.settingsPreferenceBackground,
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
