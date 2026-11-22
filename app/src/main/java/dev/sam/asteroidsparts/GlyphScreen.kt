package dev.sam.asteroidsparts

import android.provider.Settings
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val glyphBrightnessLevels = listOf(
    31, 62, 93, 124, 155, 186, 217, 255
)

private data class GlyphCategory(
    val title: String,
    val summary: String,
    val iconPath: String
)

private val glyphCategories = listOf(
    GlyphCategory(
        "Calls & notifications",
        "Animations and essential alerts",
        "M12 22c1.1 0 2-.9 2-2h-4c0 1.1.9 2 2 2z " +
                "M18 16v-5c0-3.1-1.6-5.6-4.5-6.3V4a1.5 " +
                "1.5 0 0 0-3 0v.7C7.6 5.4 6 7.9 6 11v5l-2 2v1h16v-1z"
    ),
    GlyphCategory(
        "Flip to Glyph",
        "Customize face-down behavior",
        "M17 1H7C5.9 1 5 1.9 5 3v18c0 1.1.9 2 2 2h10" +
                "c1.1 0 2-.9 2-2V3c0-1.1-.9-2-2-2z" +
                "M17 19H7V5h10z"
    ),
    GlyphCategory(
        "Charging & progress",
        "Battery and media indicators",
        "M15 2H9v2H7v18h10V4h-2z" +
                "M11 20v-6H8l5-8v6h3z"
    ),
    GlyphCategory(
        "Music & audio",
        "Visualizer and volume feedback",
        "M4 10h3v4H4zM9 5h3v14H9z" +
                "M14 2h3v20h-3zM19 8h3v8h-3z"
    ),
    GlyphCategory(
        "Schedules",
        "Manage when Glyph lights are active",
        "M12 2a10 10 0 1 0 0 20a10 10 0 0 0 0-20z" +
                "M11 6h2v5l4 2-1 2-5-3z"
    ),
    GlyphCategory(
        "Auto Generator",
        "Generate Glyph animations from any audio",
        "M3 10h2v4H3zM7 6h2v12H7zM11 2h2v20H11z" +
                "M15 6h2v12H15zM19 10h2v4H19z"
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
fun GlyphScreen(onBack: () -> Unit) {

    val alertsStateHolder = rememberSaveableStateHolder()

    var flipToGlyphEnabled by rememberSaveable {
        mutableStateOf(false)
    }

    var glyphEnabled by rememberSaveable {
        mutableStateOf(true)
    }

    var brightnessLevel by rememberSaveable {
        mutableIntStateOf(3)
    }

    var batterySaver by rememberSaveable {
        mutableStateOf(false)
    }

    var section by rememberSaveable {
        mutableStateOf<String?>(null)
    }

    // Play the cinematic entrance only the first time this Glyph screen opens.
    // Navigating back from an option page never replays it.
    var overviewEntrancePlayed by rememberSaveable { mutableStateOf(false) }

    val sheetState = rememberStandardBottomSheetState(
        initialValue = SheetValue.PartiallyExpanded,
        skipHiddenState = true
    )

    val brightness =
        glyphBrightnessLevels[brightnessLevel - 1] / 255f

    if (section == null) {

        GlyphOverview(
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            brightnessLevel = brightnessLevel,
            batterySaver = batterySaver,
            sheetState = sheetState,
            playEntrance = !overviewEntrancePlayed,
            onEntranceFinished = { overviewEntrancePlayed = true },
            onGlyphChange = { glyphEnabled = it },
            onBrightnessChange = { brightnessLevel = it },
            onBatterySaverChange = { batterySaver = it },
            onCategoryClick = { section = it },
            onBack = onBack
        )
    } else if (section == "Calls & notifications") {

        alertsStateHolder.SaveableStateProvider(
            key = "calls-notifications"
        ) {
            CallsNotificationsScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                onBack = { section = null }
            )
        }

    } else if (section == "Charging & progress") {

        alertsStateHolder.SaveableStateProvider(
            key = "charging-progress"
        ) {
            ChargingProgressScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                onBack = { section = null }
            )
        }


    } else if (section == "Music & audio") {

        alertsStateHolder.SaveableStateProvider(
            key = "music-audio"
        ) {
            MusicAudioScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                onBack = { section = null }
            )
        }


    } else if (section == "Schedules") {

        alertsStateHolder.SaveableStateProvider(
            key = "schedule-glyph"
        ) {
            ScheduleGlyphScreen(
                onBack = { section = null }
            )
        }

    } else if (section == "Auto Generator") {

        alertsStateHolder.SaveableStateProvider(
            key = "auto-generator"
        ) {
            AutoGeneratorScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                onBack = { section = null }
            )
        }

    } else if (section == "Flip to Glyph") {




        FlipToGlyphScreen(
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            enabled = flipToGlyphEnabled,
            onEnabledChange = {
                flipToGlyphEnabled = it
            },
            onBack = {
                section = null
            }
        )

    } else {

        // Fallback for unknown categories only. All active categories
        // above have dedicated screens.
        SettingsPage(
            title = "Glyph interface",
            onBack = { section = null }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "This settings section is unavailable.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlyphOverview(
    glyphEnabled: Boolean,
    brightness: Float,
    brightnessLevel: Int,
    batterySaver: Boolean,
    sheetState: SheetState,
    playEntrance: Boolean,
    onEntranceFinished: () -> Unit,
    onGlyphChange: (Boolean) -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onBatterySaverChange: (Boolean) -> Unit,
    onCategoryClick: (String) -> Unit,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // Respect the Android system's animator-duration setting.
    val animationsEnabled = remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) > 0f
    }
    val animateEntrance = playEntrance && animationsEnabled
    val settledBrightness = if (glyphEnabled) {
        0.25f + brightness.coerceIn(0f, 1f) * 0.75f
    } else {
        0f
    }

    val phoneOpacity = remember { Animatable(if (animateEntrance) 0f else 1f) }
    val upperLeft = remember { Animatable(if (animateEntrance) 0f else settledBrightness) }
    val right = remember { Animatable(if (animateEntrance) 0f else settledBrightness) }
    val lowerLeft = remember { Animatable(if (animateEntrance) 0f else settledBrightness) }
    var panelVisible by remember { mutableStateOf(!animateEntrance) }
    var entranceComplete by remember { mutableStateOf(!animateEntrance) }
    var previewReplay by remember { mutableIntStateOf(0) }
    var lastPreviewReplay by remember { mutableIntStateOf(0) }
    var lastGlyphEnabled by remember { mutableStateOf(glyphEnabled) }

    // Visual-only choreography: A1 -> B1 -> A2; then return to saved state.
    suspend fun lightSequence() {
        coroutineScope {
            launch { upperLeft.snapTo(0f) }
            launch { right.snapTo(0f) }
            launch { lowerLeft.snapTo(0f) }
        }
        coroutineScope {
            launch { upperLeft.animateTo(1f, tween(290, easing = FastOutSlowInEasing)) }
            launch {
                delay(120)
                right.animateTo(1f, tween(290, easing = FastOutSlowInEasing))
            }
            launch {
                delay(240)
                lowerLeft.animateTo(1f, tween(290, easing = FastOutSlowInEasing))
            }
        }
        val destination = if (glyphEnabled) settledBrightness else 0f
        val settleMs = if (glyphEnabled) 190 else 290
        coroutineScope {
            launch { upperLeft.animateTo(destination, tween(settleMs)) }
            launch { right.animateTo(destination, tween(settleMs)) }
            launch { lowerLeft.animateTo(destination, tween(settleMs)) }
        }
    }

    LaunchedEffect(Unit) {
        if (animateEntrance) {
            // The sheet is not composed while the phone and LEDs appear.
            phoneOpacity.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            lightSequence()
            panelVisible = true
            entranceComplete = true
        }
        if (playEntrance) onEntranceFinished()
    }

    LaunchedEffect(glyphEnabled, brightness, previewReplay, entranceComplete) {
        if (!entranceComplete) return@LaunchedEffect
        val shouldReplay = previewReplay != lastPreviewReplay
        val switchedOn = glyphEnabled && !lastGlyphEnabled
        lastGlyphEnabled = glyphEnabled
        lastPreviewReplay = previewReplay
        if (animationsEnabled && (shouldReplay || switchedOn)) {
            lightSequence()
        } else {
            // Slider changes and switching OFF change LED values smoothly.
            val duration = if (animationsEnabled) 230 else 0
            coroutineScope {
                launch { upperLeft.animateTo(settledBrightness, tween(duration)) }
                launch { right.animateTo(settledBrightness, tween(duration)) }
                launch { lowerLeft.animateTo(settledBrightness, tween(duration)) }
            }
        }
    }

    val scaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = sheetState
    )

    val expanded =
        sheetState.currentValue == SheetValue.Expanded

    fun handleBack() {
        if (expanded && sheetState.hasPartiallyExpandedState) {
            scope.launch {
                sheetState.partialExpand()
            }
        } else {
            onBack()
        }
    }

    BackHandler {
        handleBack()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {

            // Compact, fixed Android Settings header.
            TopAppBar(
                title = {
                    Text("Glyph interface")
                },
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = { handleBack() },
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        SettingsArrow(back = true)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface
                ),
                windowInsets = WindowInsets(0, 0, 0, 0)
            )

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {

                val availableHeight = maxHeight

                // Collapsed position: full device preview.
                val peekHeight = minOf(
                    284.dp,
                    availableHeight * 0.72f
                )

                val heroHeight = availableHeight - peekHeight

                // Expanded position: the sheet stops at the device midpoint.
                val expandedHeight = (
                        availableHeight - heroHeight * 0.50f
                        ).coerceIn(peekHeight, availableHeight)

                val deviceHeight = minOf(
                    heroHeight - 12.dp,
                    420.dp,
                    (maxWidth - 40.dp) * (344f / 163f)
                ).coerceAtLeast(1.dp)

                // Start entirely below the viewport and slide up only after
                // the phone and LED entrance has finished. This avoids relying
                // on AnimatedVisibility overload resolution.
                val panelOffset by animateDpAsState(
                    targetValue = if (panelVisible) 0.dp else availableHeight,
                    animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                    label = "Glyph panel entrance"
                )

                // The phone remains stationary at its approved size and position.
                // Only LED tint and overall phone opacity change during entrance.
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heroHeight)
                            .align(Alignment.TopCenter),
                        contentAlignment = Alignment.Center
                    ) {
                        GlyphDevicePreview(
                            enabled = glyphEnabled,
                            brightness = brightness,
                            previewHeight = deviceHeight,
                            levels = GlyphPreviewLevels(
                                upperLeft = upperLeft.value,
                                right = right.value,
                                lowerLeft = lowerLeft.value
                            ),
                            modifier = Modifier
                                .graphicsLayer { alpha = phoneOpacity.value }
                                .clickable(
                                    enabled = entranceComplete,
                                    role = Role.Button,
                                    onClickLabel = "Replay Glyph awakening"
                                ) { previewReplay++ }
                        )
                    }

                    // The whole sheet starts below the viewport. The parent
                    // clips it, so the panel cannot appear prematurely.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .offset(y = panelOffset)
                    ) {
                        BottomSheetScaffold(
                            scaffoldState = scaffoldState,
                            modifier = Modifier.fillMaxSize(),
                            containerColor = Color.Transparent,
                            sheetContainerColor = colors.surfaceContainer,
                            sheetContentColor = colors.onSurface,
                            sheetPeekHeight = peekHeight,
                            sheetShape = RoundedCornerShape(
                                topStart = 32.dp,
                                topEnd = 32.dp
                            ),
                            sheetTonalElevation = 0.dp,
                            sheetShadowElevation = 0.dp,

                            // Our handle is inside the sheet,
                            // allowing its total height to be controlled.
                            sheetDragHandle = null,

                            sheetContent = {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(expandedHeight)
                                ) {

                                    // Native Material drag handle.
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = if (expanded)
                                                    "Collapse settings"
                                                else
                                                    "Expand settings"
                                            ) {
                                                scope.launch {
                                                    if (expanded) {
                                                        if (sheetState.hasPartiallyExpandedState) {
                                                            sheetState.partialExpand()
                                                        }
                                                    } else {
                                                        sheetState.expand()
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BottomSheetDefaults.DragHandle()
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .verticalScroll(
                                                rememberScrollState()
                                            )
                                            .padding(horizontal = 16.dp)
                                            .padding(bottom = 24.dp),
                                        verticalArrangement =
                                            Arrangement.spacedBy(20.dp)
                                    ) {

                                        GlyphQuickControls(
                                            enabled = glyphEnabled,
                                            brightnessLevel = brightnessLevel,
                                            onEnabledChange = onGlyphChange,
                                            onBrightnessChange = onBrightnessChange
                                        )

                                        if (!expanded) {
                                            TextButton(
                                                onClick = {
                                                    scope.launch {
                                                        sheetState.expand()
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text("Swipe up for more settings")
                                            }
                                        }

                                        SettingsGroup(
                                            title = "Personalization"
                                        ) {
                                            glyphCategories.forEachIndexed {
                                                    index, category ->

                                                GlyphCategoryRow(
                                                    category = category,
                                                    index = index,
                                                    count = glyphCategories.size,
                                                    onClick = {
                                                        onCategoryClick(category.title)
                                                    }
                                                )
                                            }
                                        }

                                        SettingsGroup(
                                            title = "Power management"
                                        ) {
                                            SwitchPreference(
                                                title = "Follow battery saver",
                                                summary = "Turn off Glyph lights when battery saver is enabled",
                                                checked = batterySaver,
                                                onCheckedChange = onBatterySaverChange
                                            )
                                        }

                                        Text(
                                            text = "Glyph lights provide visual feedback using the LEDs on the back of your phone.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.padding(
                                                horizontal = 16.dp
                                            )
                                        )
                                    }
                                }
                            }
                        ) {
                            // Preview is drawn in the layer behind this scaffold.
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlyphQuickControls(
    enabled: Boolean,
    brightnessLevel: Int,
    onEnabledChange: (Boolean) -> Unit,
    onBrightnessChange: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val darkTheme = isSystemInDarkTheme()

    val masterColor = when {
        !enabled -> colors.surfaceContainerHigh
        darkTheme -> colors.primary
        else -> colors.primaryContainer
    }

    val masterContentColor = when {
        !enabled -> colors.onSurface
        darkTheme -> colors.onPrimary
        else -> colors.onPrimaryContainer
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {

        // Rounded master control.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = masterColor,
            contentColor = masterContentColor
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = enabled,
                        role = Role.Switch,
                        onValueChange = onEnabledChange
                    )
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                Text(
                    text = "Glyph lights",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )

                Switch(
                    checked = enabled,
                    onCheckedChange = null,
                    thumbContent = {
                        Text(
                            text = if (enabled) "✓" else "×",
                            style = MaterialTheme.typography.labelLarge
                        )
                    },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.onPrimaryContainer,
                        checkedThumbColor = colors.primaryContainer,
                        checkedIconColor = colors.onPrimaryContainer
                    )
                )
            }
        }

        // Rounded brightness control.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh
        ) {

            Column(
                modifier = Modifier.padding(
                    horizontal = 20.dp,
                    vertical = 14.dp
                )
            ) {

                val contentAlpha =
                    if (enabled) 1f else 0.38f

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Brightness",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface.copy(
                            alpha = contentAlpha
                        )
                    )

                    Text(
                        text = "$brightnessLevel/8",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant.copy(
                            alpha = contentAlpha
                        )
                    )
                }

                Slider(
                    value = brightnessLevel.toFloat(),
                    onValueChange = {
                        onBrightnessChange(
                            it.roundToInt().coerceIn(1, 8)
                        )
                    },
                    valueRange = 1f..8f,
                    steps = 6,
                    enabled = enabled
                )
            }
        }
    }
}

@Composable
private fun GlyphCategoryRow(
    category: GlyphCategory,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    val icon = remember(category.iconPath) {
        ImageVector.Builder(
            name = category.title,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).addPath(
            pathData = PathParser()
                .parsePathString(category.iconPath)
                .toNodes(),
            fill = SolidColor(Color.Black)
        ).build()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(preferenceShape(index, count))
            .background(colors.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .heightIn(min = 76.dp)
            .padding(
                horizontal = 16.dp,
                vertical = 14.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface
            )

            Text(
                text = category.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }

        SettingsArrow()
    }
}