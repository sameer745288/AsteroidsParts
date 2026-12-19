package dev.sam.asteroidsparts.features.assist

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import dev.sam.asteroidsparts.features.actions.apps.LauncherApp
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalog
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalogState
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppSnapshot
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.preferenceShape
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSheetBackground
import dev.sam.asteroidsparts.ui.theme.settingsSheetPreferenceBackground
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Composable
internal fun rememberAssistSnackbar(editor: AssistSettingsEditor): SnackbarHostState {
    val snackbar = remember { SnackbarHostState() }
    val owner = LocalLifecycleOwner.current
    val message = stringResource(R.string.assist_save_error)
    LaunchedEffect(editor, owner, message) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            editor.failures.collectLatest { snackbar.showSnackbar(message) }
        }
    }
    return snackbar
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AssistActionPicker(
    gesture: AssistGesture,
    model: AssistSettingsModel,
    onBack: () -> Unit,
) {
    val state by model.settings.collectAsStateWithLifecycle()
    val snackbar = rememberAssistSnackbar(model.editor)
    val resources = LocalContext.current.resources
    val systemActions = resources.getBoolean(R.bool.assist_system_actions_available)
    val foregroundLaunch = resources.getBoolean(R.bool.assist_foreground_preview_available)
    val settings = (state as? AssistSettingsState.Ready)?.settings
    val action = settings?.assignment(gesture.press)
    var chosenTab by rememberSaveable(gesture) { mutableStateOf<AssistPickerTab?>(null) }
    val functionsScroll = rememberLazyListState()
    val appsScroll = rememberLazyListState()
    val searchText = rememberTextFieldState()
    val query = remember(searchText) { derivedStateOf { searchText.text.toString().trim() } }
    val searchMotion = MaterialTheme.motionScheme
    val searchState = rememberContainedSearchBarState(
        animationSpecForContentFadeIn = searchMotion.fastEffectsSpec(),
        animationSpecForContentFadeOut = searchMotion.fastEffectsSpec(),
    )
    val scope = rememberCoroutineScope()
    val motionEnabled = scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f

    SettingsPage(gesture.label, onBack) { padding ->
        if (action == null) {
            Column(Modifier.padding(padding).padding(horizontal = 16.dp)) {
                AssistSettingsStatus(state)
            }
            return@SettingsPage
        }

        val tab = assistPickerTab(action, chosenTab)
        // Once requested, keep the one catalog subscription across section changes
        // in this visible picker. Stopping the activity releases it and its cache.
        var keepCatalog by remember { mutableStateOf(false) }
        LifecycleStartEffect(Unit) {
            onStopOrDispose { keepCatalog = false }
        }
        val needsApps = tab == AssistPickerTab.Apps || action is ActionSpec.LaunchApp
        val catalog = if (needsApps || keepCatalog) model.launcherApps else null
        val apps = catalog?.state?.collectAsStateWithLifecycle()?.value
        val snapshot = (apps as? LauncherAppCatalogState.Ready)?.snapshot
        val enabled = settings.enabled

        // The destination is usable on the first frame. Only its drawing fades in.
        val showApps = tab == AssistPickerTab.Apps
        val sectionAlpha = remember(tab, motionEnabled) { Animatable(if (motionEnabled) .8f else 1f) }
        LaunchedEffect(sectionAlpha) {
            sectionAlpha.animateTo(1f, tween(durationMillis = 120))
        }
        val currentAction by rememberUpdatedState(action)
        val canAssign by rememberUpdatedState(enabled)
        val onAssign: (ActionSpec) -> Unit = remember(model, gesture) {
            { candidate ->
                if (canAssign && candidate != currentAction) {
                    model.editor.assign(gesture.press, candidate)
                }
            }
        }
        val results = if (showApps && snapshot != null) rememberFilteredApps(snapshot, query) else null
        val colors = MaterialTheme.colorScheme
        val fieldColor = colors.settingsSheetPreferenceBackground
        val searchColors = SearchBarDefaults.colors(
            containerColor = fieldColor,
            inputFieldColors = SearchBarDefaults.inputFieldColors(
                focusedContainerColor = fieldColor,
                unfocusedContainerColor = fieldColor,
                disabledContainerColor = fieldColor,
            ),
        )
        val searchInput: @Composable () -> Unit = {
            val focusManager = LocalFocusManager.current
            SearchBarDefaults.InputField(
                textFieldState = searchText,
                searchBarState = searchState,
                onSearch = { focusManager.clearFocus() },
                colors = searchColors.inputFieldColors,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.assist_search)) },
                leadingIcon = {
                    if (searchState.targetValue == SearchBarValue.Expanded) {
                        IconButton(onClick = { scope.launch { searchState.animateToCollapsed() } }) {
                            Icon(painterResource(R.drawable.ic_assist_arrow_back), contentDescription = stringResource(R.string.assist_close_search))
                        }
                    } else {
                        Icon(painterResource(R.drawable.ic_assist_search), contentDescription = null)
                    }
                },
                trailingIcon = {
                    if (searchText.text.isNotEmpty()) {
                        IconButton(onClick = { searchText.edit { replace(0, length, "") } }) {
                            Icon(painterResource(R.drawable.ic_assist_close), contentDescription = stringResource(R.string.assist_clear_search))
                        }
                    }
                },
            )
        }

        val header: @Composable () -> Unit = {
            val app = action as? ActionSpec.LaunchApp
            AssistPreview(
                gesture, action, enabled,
                if (app != null) catalog else null,
                if (app != null) apps else null,
            )
            AssistPickerTabs(tab, Modifier.padding(horizontal = 16.dp)) {
                keepCatalog = true
                chosenTab = it
            }
        }
        val search: @Composable () -> Unit = {
            SearchBar(
                state = searchState,
                inputField = searchInput,
                colors = searchColors,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        val expanded = showApps && searchState.targetValue == SearchBarValue.Expanded
        val covered by remember(searchState) {
            derivedStateOf { searchState.currentValue == SearchBarValue.Expanded && !searchState.isAnimating }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // A short window must still be scrollable when the approved full-width
            // artwork would consume the viewport. Use the same list, never a nested one.
            // Reserve space for system bars, expanded toolbar, selector, search and one row.
            val short = maxHeight < (maxWidth - 32.dp) * (200f / 340f) + 400.dp
            val scroll = when {
                short -> rememberLazyListState()
                showApps -> appsScroll
                else -> functionsScroll
            }
            val background = MaterialTheme.colorScheme.settingsPageBackground
            val fade = if (!short) Modifier.graphicsLayer {
                alpha = sectionAlpha.value
            } else Modifier.drawWithContent {
                drawContent()
                val opacity = 1f - sectionAlpha.value
                if (opacity > 0f) {
                    val top = scroll.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "picker_header" }
                        ?.let { (it.offset + it.size).toFloat().coerceIn(0f, size.height) } ?: 0f
                    drawRect(background, Offset(0f, top), Size(size.width, size.height - top), alpha = opacity)
                }
            }
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                if (!short) header()
                val body = Modifier.weight(1f).fillMaxWidth().then(fade)
                Column(body) {
                    if (!short && showApps) search()
                    if (short || !covered) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().selectableGroup(),
                            state = scroll,
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (short) {
                                item(key = "picker_header", contentType = "header") { header() }
                                if (showApps) item(key = "search", contentType = "search") { search() }
                            }
                            if (!enabled) {
                                item(key = "disabled", contentType = "message") {
                                    AssistMessage(stringResource(R.string.assist_disabled))
                                }
                            }
                            if (!showApps) {
                                functionRows(action, enabled, { it.isAvailable(systemActions, foregroundLaunch) }, onAssign)
                            } else if (!covered && catalog != null && apps != null) {
                                appRows(apps, catalog, results, query, action, enabled, onAssign)
                            }
                        }
                    }
                }
            }
        }
        if (!expanded) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.BottomCenter) {
                SnackbarHost(snackbar)
            }
        }
        if (showApps && catalog != null && apps != null) {
            // The native expanded search owns its window, IME and back behavior.
            ExpandedFullScreenContainedSearchBar(
                state = searchState,
                inputField = searchInput,
                colors = searchColors.copy(containerColor = colors.settingsSheetBackground),
            ) {
                Box(Modifier.fillMaxSize().imePadding()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().selectableGroup(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        appRows(
                            apps, catalog, results, query, action, enabled, onAssign,
                            rowColor = colors.settingsSheetPreferenceBackground,
                        )
                    }
                    if (expanded) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
}

@Composable
private fun AssistPreview(
    gesture: AssistGesture,
    action: ActionSpec,
    enabled: Boolean,
    catalog: LauncherAppCatalog<Bitmap>?,
    apps: LauncherAppCatalogState?,
) {
    val snapshot = (apps as? LauncherAppCatalogState.Ready)?.snapshot
    val icon = if (action is ActionSpec.LaunchApp && catalog != null && snapshot != null) {
        rememberLauncherIcon(catalog, snapshot, action.component)
    } else null
    Box(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)) {
        AssistKeyDevicePreview(
            enabled = enabled, gesture = gesture, action = action,
            actionLabel = action.summary(apps ?: LauncherAppCatalogState.Loading),
            appIcon = icon,
        )
    }
}

@Composable
private fun rememberFilteredApps(
    snapshot: LauncherAppSnapshot,
    query: State<String>,
): State<AssistAppSearchResult?> = key(snapshot, query) {
    val owner = LocalLifecycleOwner.current
    val all = remember(snapshot) { AssistAppSearchResult("", snapshot.entries) }
    val initial = remember { if (query.value.isEmpty()) all else null }
    // Leave the last accepted result in the lazy layout until its replacement
    // is ready. Clearing publishes the full snapshot without worker dispatch.
    produceState(initial, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshot.searchForPicker(snapshotFlow { query.value }).collect {
                if (it.query == query.value) value = it
            }
        }
    }
}

@Composable
internal fun AssistPickerTabs(
    current: AssistPickerTab,
    modifier: Modifier = Modifier,
    onSelect: (AssistPickerTab) -> Unit,
) = AssistSegments(
    AssistPickerTab.entries.map { stringResource(it.label) }, current.ordinal, modifier,
) { onSelect(AssistPickerTab.entries[it]) }

/** Two connected choices. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AssistSegments(
    labels: List<String>,
    current: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth()
            .height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        labels.forEachIndexed { index, label ->
            val checked = index == current
            ToggleButton(
                checked = checked,
                onCheckedChange = { if (it) onSelect(index) },
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    .semantics {
                        role = Role.RadioButton
                        selected = checked
                    },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    else -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

internal fun LazyListScope.functionRows(
    selected: ActionSpec,
    enabled: Boolean,
    isAvailable: (ActionSpec) -> Boolean,
    onSelect: (ActionSpec) -> Unit,
    functions: Map<AssistCategory, List<Pair<ActionSpec, AssistFunctionDisplay>>> = assistFunctions,
) {
    functions.forEach { (category, choices) ->
        item(key = "category_${category.name}", contentType = "category") {
            Text(
                stringResource(category.title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 32.dp, top = 12.dp, bottom = 10.dp)
                    .semantics { heading() },
            )
        }
        itemsIndexed(choices, contentType = { _, _ -> "function" }, key = { _, (action, _) ->
            (action as? ActionSpec.Function)?.function?.persistentId ?: "none"
        }) { index, (action, display) ->
            val available = isAvailable(action)
            AssistChoiceRow(
                label = stringResource(display.label),
                description = (if (available) display.description else R.string.assist_function_requires_rom)
                    ?.let { stringResource(it) },
                index = index, count = choices.size, selected = selected == action, enabled = enabled && available,
                onSelect = { onSelect(action) },
                leading = { Icon(painterResource(display.icon), null, Modifier.size(24.dp)) },
            )
        }
    }
}

internal fun LazyListScope.appRows(
    state: LauncherAppCatalogState,
    catalog: LauncherAppCatalog<Bitmap>,
    results: State<AssistAppSearchResult?>?,
    query: State<String>,
    action: ActionSpec,
    enabled: Boolean,
    onSelect: (ActionSpec) -> Unit,
    rowColor: Color = Color.Unspecified,
) {
    when (state) {
        LauncherAppCatalogState.Loading -> item(key = "apps_loading", contentType = "apps_loading") {
            AssistMessage(stringResource(R.string.assist_loading_apps))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        LauncherAppCatalogState.Unavailable -> item(key = "apps_unavailable", contentType = "apps_unavailable") {
            AssistMessage(stringResource(R.string.assist_apps_unavailable))
            TextButton(onClick = catalog::retry, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(R.string.assist_retry)) }
        }
        LauncherAppCatalogState.Error -> item(key = "apps_error", contentType = "apps_error") {
            AssistMessage(stringResource(R.string.assist_apps_error), error = true)
            TextButton(onClick = catalog::retry, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(R.string.assist_retry)) }
        }
        is LauncherAppCatalogState.Ready -> {
            val snapshot = state.snapshot
            val assigned = action as? ActionSpec.LaunchApp
            if (assigned != null && snapshot.find(assigned.component) == null) {
                item(key = "missing_assignment", contentType = "missing_assignment") {
                    AssistChoiceRow(
                        label = assigned.component.packageName,
                        description = stringResource(R.string.assist_assigned_unavailable),
                        appRow = true, index = 0, count = 1, selected = true, enabled = false, onSelect = {},
                        leading = { LauncherPlaceholder() },
                        rowColor = rowColor,
                    )
                }
            }
            val result = results?.value ?: return
            if (result.apps.isEmpty()) {
                item(key = "apps_empty", contentType = "apps_empty") {
                    if (query.value == result.query) {
                        val message = if (snapshot.entries.isEmpty()) R.string.assist_apps_empty else R.string.assist_no_matches
                        AssistMessage(stringResource(message))
                    }
                }
            }
            itemsIndexed(
                result.apps,
                key = { _, app -> app.key },
                contentType = { _, _ -> "application" },
            ) { index, app ->
                LauncherChoice(
                    catalog, snapshot, app, index, result.apps.size,
                    assigned?.component == app.component, enabled, result.query, query, onSelect, rowColor,
                )
            }
        }
    }
}

@Composable
private fun LauncherChoice(
    catalog: LauncherAppCatalog<Bitmap>,
    snapshot: LauncherAppSnapshot,
    app: LauncherApp,
    index: Int,
    count: Int,
    selected: Boolean,
    enabled: Boolean,
    resultQuery: String,
    query: State<String>,
    onSelect: (ActionSpec) -> Unit,
    rowColor: Color,
) {
    val current = remember(resultQuery, query) { derivedStateOf { resultQuery == query.value } }
    // Keep the row and its icon in composition during a pending edit.
    // Read the live query for drawing and input so outdated rows cannot flash or be picked.
    val semantics = if (current.value) Modifier else Modifier.clearAndSetSemantics {}
    AssistChoiceRow(
        label = app.appLabel, description = snapshot.detail(app), appRow = true,
        index = index, count = count, selected = selected, enabled = enabled && current.value,
        onSelect = { if (current.value) onSelect(ActionSpec.LaunchApp(app.component)) },
        leading = { LauncherAppIcon(catalog, snapshot, app) },
        rowModifier = semantics.drawWithContent { if (current.value) drawContent() },
        rowColor = rowColor,
    )
}

@Composable
private fun LauncherAppIcon(
    catalog: LauncherAppCatalog<Bitmap>,
    snapshot: LauncherAppSnapshot,
    app: LauncherApp,
) {
    val bitmap = rememberLauncherIcon(catalog, snapshot, app.component)
    if (bitmap != null) {
        val image = remember(bitmap) { bitmap.asImageBitmap() }
        Image(image, contentDescription = null, modifier = Modifier.size(40.dp))
    } else {
        LauncherPlaceholder()
    }
}

@Composable
private fun LauncherPlaceholder() {
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_assist_apps), contentDescription = null)
    }
}

@Composable
internal fun rememberLauncherIcon(
    catalog: LauncherAppCatalog<Bitmap>,
    snapshot: LauncherAppSnapshot,
    component: LauncherComponent,
): Bitmap? {
    val owner = LocalLifecycleOwner.current
    val bitmap = remember(catalog, snapshot, component) {
        mutableStateOf(catalog.cachedIcon(snapshot, component))
    }
    val icon = bitmap.value
    if (icon == null) {
        // Only unresolved rows observe STARTED. A successful load disposes its
        // observer, while removing a row still cancels any pending request.
        LaunchedEffect(bitmap, owner) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                bitmap.value = catalog.loadIcon(snapshot, component)
            }
        }
    }
    return icon
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AssistChoiceRow(
    label: String,
    description: String?,
    index: Int,
    count: Int,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    leading: @Composable () -> Unit,
    appRow: Boolean = false,
    rowModifier: Modifier = Modifier,
    rowColor: Color = Color.Unspecified,
) {
    val shape = remember(index, count) { preferenceShape(index, count) }
    val colors = MaterialTheme.colorScheme
    ListItem(
        selected = selected,
        onClick = onSelect,
        modifier = rowModifier.fillMaxWidth().padding(horizontal = 16.dp)
            .heightIn(min = if (appRow) 72.dp else 56.dp).semantics { role = Role.RadioButton },
        shapes = ListItemDefaults.shapes(shape = shape, selectedShape = shape),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (appRow) 16.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        enabled = enabled,
        leadingContent = leading,
        supportingContent = description?.let { detail -> { Text(detail) } },
        trailingContent = { RadioButton(selected = selected, onClick = null, enabled = enabled) },
        colors = ListItemDefaults.colors(
            containerColor = if (rowColor != Color.Unspecified) rowColor else colors.settingsPreferenceBackground,
            selectedContainerColor = colors.secondaryContainer,
            selectedContentColor = colors.onSecondaryContainer,
            selectedLeadingContentColor = colors.onSecondaryContainer,
            selectedSupportingContentColor = colors.onSecondaryContainer,
        ),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun AssistSettingsStatus(state: AssistSettingsState) {
    when (state) {
        AssistSettingsState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        AssistSettingsState.Unavailable -> AssistMessage(stringResource(R.string.assist_load_error), error = true)
        is AssistSettingsState.Ready -> Unit
    }
}

@Composable
private fun AssistMessage(message: String, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(
        message,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) colors.error else colors.onSurfaceVariant,
    )
}
