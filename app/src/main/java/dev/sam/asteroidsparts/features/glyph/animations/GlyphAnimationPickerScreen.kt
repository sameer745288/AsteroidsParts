package dev.sam.asteroidsparts.features.glyph.animations

import android.util.Log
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
import android.content.Context
import dev.sam.asteroidsparts.features.glyph.engine.generatedLibrary
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource
import dev.sam.asteroidsparts.features.glyph.engine.PreviewAttempt
import dev.sam.asteroidsparts.features.glyph.engine.runForegroundGlyphPreview
import dev.sam.asteroidsparts.features.glyph.engine.playGlyphPreview
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSearchBackground
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.ui.components.SettingsBackButton
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPageTitle
import dev.sam.asteroidsparts.ui.components.preferenceShape

/** Shared CSV picker with lifecycle-bound real animation previews. */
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
    assetCategory: String,
    reversePreview: Boolean = false,
    notificationPattern: String = "Sharp",
    customPatterns: List<String> = emptyList()
) {
    var draft by rememberSaveable(title, assetCategory, selectedPattern) { mutableStateOf(selectedPattern) }
    var query by rememberSaveable(title, assetCategory) { mutableStateOf("") }
    var previewPattern by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableIntStateOf(0) }
    var previewStatus by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val activity = remember(context) { context.previewActivity() }
    val attempt = remember(activity, requestId, previewPattern, assetCategory, reversePreview,
        notificationPattern, glyphEnabled, brightness) { PreviewAttempt() }
    val latestAttempt by rememberUpdatedState(attempt)
    val frames = remember(attempt) { MutableStateFlow(GlyphFrame.Off) }
    val frame by frames.collectAsState()
    val levels = frame.toPreviewLevels(brightness)
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val bundled = remember(bundledPatterns) {
        bundledPatterns.distinct().sortedBy { it.lowercase() }
    }
    val retained by produceState<List<String>>(emptyList(), context) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { context.generatedLibrary().list() }
    }
    val custom = remember(customPatterns, bundled, retained) {
        (customPatterns + retained).distinct().filterNot { it in bundled }.sortedBy { it.lowercase() }
    }
    val allPatterns = bundled + custom
    val filteredBundled = bundled.filter { patternLabel(it).contains(query.trim(), ignoreCase = true) }
    val filteredCustom = custom.filter { patternLabel(it).contains(query.trim(), ignoreCase = true) }

    fun stopPreview() {
        requestId++
        attempt.dispose()
        frames.value = GlyphFrame.Off
        previewPattern = null
        previewStatus = null
    }

    fun startPreview(pattern: String) {
        requestId++
        attempt.dispose()
        previewStatus = null
        previewPattern = if (glyphEnabled && pattern in allPatterns &&
            activity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true) pattern else null
    }

    fun playOrStop(pattern: String) {
        if (previewPattern == pattern) stopPreview() else startPreview(pattern)
    }

    // Do not continue physical previews while the activity loses the foreground.
    DisposableEffect(activity, attempt) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_DESTROY) stopPreview()
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose {
            attempt.dispose()
            activity?.lifecycle?.removeObserver(observer)
        }
    }

    LaunchedEffect(attempt) {
        val pattern = previewPattern ?: return@LaunchedEffect
        if (!glyphEnabled || activity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) != true) {
            stopPreview()
            return@LaunchedEffect
        }
        try {
            val source = GlyphPreviewSource.resolve(assetCategory, pattern, notificationPattern)
            previewStatus = "Loading pattern…"
            runForegroundGlyphPreview(context, attempt) {
                playGlyphPreview(context, source.path, reversePreview, source.forwardReverse,
                    onTransport = { physical -> attempt.publish {
                        previewStatus = if (physical) "Playing on your Glyph lights" else "Playing on screen only"
                    } },
                    onFrame = { next -> attempt.publish { frames.value = next } })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            attempt.finish {
                frames.value = GlyphFrame.Off
                if (latestAttempt === attempt) {
                    Log.w("GlyphPreview", "Pattern preview failed", e)
                    previewStatus = "Couldn’t play this preview. Try again."
                    previewPattern = null
                }
            }
        } finally {
            attempt.finish {
                frames.value = GlyphFrame.Off
                if (latestAttempt === attempt) {
                    previewPattern = null
                    previewStatus = null
                }
            }
        }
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
                title = { SettingsPageTitle(title, maxLines = 1) },
                navigationIcon = {
                    SettingsBackButton(onClick = { stopPreview(); onBack() })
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
                        illuminated = glyphEnabled && draft in allPatterns,
                        brightness = brightness,
                        playing = previewPattern != null,
                        previewEnabled = glyphEnabled && (draft in allPatterns || previewPattern != null),
                        levels = if (previewPattern != null) levels else null,
                        onPreview = {
                            val playing = previewPattern
                            if (playing != null) playOrStop(playing) else playOrStop(draft)
                        }
                    )
                    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(previewPattern?.let { "Previewing ${patternLabel(it)}" } ?: patternLabel(draft),
                            style = MaterialTheme.typography.titleLarge)
                        Text(previewStatus ?: "Tap play to preview this pattern",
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
                        Text("Built-in patterns", style = MaterialTheme.typography.titleSmall,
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
                                    startPreview(name)
                                })
                        }
                    }
                }
                if (filteredCustom.isNotEmpty()) {
                    item(key = "custom-heading") {
                        Text("Custom patterns", style = MaterialTheme.typography.titleSmall,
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
                                    startPreview(name)
                                })
                        }
                    }
                }
                if (allPatterns.isEmpty()) {
                    item(key = "no-patterns") {
                        Text("No patterns are available.",
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                } else if (filteredBundled.isEmpty() && filteredCustom.isEmpty()) {
                    item(key = "no-matches") {
                        Text("No matching patterns", color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodyMedium)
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
                                        Text("Save an animation in Auto Generator to use it here.",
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
                    OutlinedButton(onClick = { stopPreview(); onBack() }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(onClick = { stopPreview(); onApply(draft) }, enabled = draft in allPatterns,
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
            Text(patternLabel(name), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
    }
}

internal tailrec fun Context.previewActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.previewActivity()
    else -> null
}
