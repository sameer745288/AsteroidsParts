package dev.sam.asteroidsparts

import androidx.compose.animation.slideInVertically

import androidx.compose.animation.fadeOut

import androidx.compose.animation.fadeIn

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically

import androidx.compose.ui.graphics.StrokeCap

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.draw.alpha

import androidx.compose.foundation.Canvas

import androidx.compose.animation.core.RepeatMode

import androidx.compose.animation.core.rememberInfiniteTransition

import androidx.compose.animation.core.infiniteRepeatable

import androidx.compose.animation.core.animateFloat

import kotlinx.coroutines.flow.collectLatest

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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    val iconRes: Int
)

private val glyphCategories = listOf(
    GlyphCategory(
        "Calls",
        "Call animations and per-contact settings",
        R.drawable.ic_glyph_calls
    ),
    GlyphCategory(
        "Notifications",
        "Notification animations and essential alerts",
        R.drawable.ic_glyph_notifications
    ),
    GlyphCategory(
        "Flip to Glyph",
        "Customize face-down behavior",
        R.drawable.ic_glyph_flip
    ),
    GlyphCategory(
        "Charging",
        "Battery level indicator",
        R.drawable.ic_glyph_charging
    ),
    GlyphCategory(
        "Progress",
        "Media progress and volume feedback",
        R.drawable.ic_glyph_progress
    ),
    GlyphCategory(
        "Music & audio",
        "Music visualizer and modes",
        R.drawable.ic_glyph_music
    ),
    GlyphCategory(
        "Schedules",
        "Manage when Glyph lights are active",
        R.drawable.ic_glyph_schedules
    ),
    GlyphCategory(
        "Auto Generator",
        "Generate Glyph animations from any audio",
        R.drawable.ic_glyph_generator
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
    } else if (section == "Calls" || section == "Notifications") {

        // Each category has its own UI state and its own Settings overview.
        val alertCategory = if (section == "Calls") {
            AlertCategory.Calls
        } else {
            AlertCategory.Notifications
        }
        alertsStateHolder.SaveableStateProvider(
            key = if (alertCategory == AlertCategory.Calls) "calls" else "notifications"
        ) {
            CallsNotificationsScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                category = alertCategory,
                onBack = { section = null }
            )
        }

    } else if (section == "Charging") {

        alertsStateHolder.SaveableStateProvider(
            key = "charging"
        ) {
            ChargingScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                onBack = { section = null }
            )
        }

    } else if (section == "Progress") {

        // Keep the former state-holder key for the media-progress picker.
        alertsStateHolder.SaveableStateProvider(
            key = "charging-progress"
        ) {
            ProgressScreen(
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
    val settingsContentScrollState = rememberScrollState()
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

    // AsteroidsParts: Keep the compact Glyph sheet anchored to Quick Controls.
    // A handle drag changes the sheet's target to PartiallyExpanded, but
    // Material 3 does not reset our nested scroll position. If we leave
    // it scrolled, the peek region shows the last Personalization rows.
    // Animate both transitions together; a new target cancels the reset.
    LaunchedEffect(sheetState, settingsContentScrollState) {
        snapshotFlow { sheetState.targetValue }.collectLatest { destination ->
            if (destination == SheetValue.PartiallyExpanded &&
                settingsContentScrollState.value != 0
            ) {
                settingsContentScrollState.animateScrollTo(
                    value = 0,
                    animationSpec = tween(
                        durationMillis = 240,
                        easing = FastOutSlowInEasing
                    )
                )
            }
        }
    }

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
                                            .verticalScroll(settingsContentScrollState)
                                            .padding(horizontal = 16.dp)
                                            .padding(bottom = 24.dp),
                                        verticalArrangement =
                                            Arrangement.spacedBy(20.dp)
                                    ) {

                                        // AsteroidsParts: Smooth hint-to-settings handoff.
                                        // Keep the quick controls and hint in one stable outer list item.
                                        // The hint owns its top gap, so removal cannot snap the list upward.
                                        Column(Modifier.fillMaxWidth()) {
                                            GlyphQuickControls(
                                                enabled = glyphEnabled,
                                                brightnessLevel = brightnessLevel,
                                                onEnabledChange = onGlyphChange,
                                                onBrightnessChange = onBrightnessChange
                                            )

                                            AnimatedVisibility(
                                                visible = sheetState.targetValue == SheetValue.PartiallyExpanded,
                                                enter = fadeIn(
                                                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                                                ) + slideInVertically(
                                                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                                    initialOffsetY = { it / 3 }
                                                ) + expandVertically(
                                                    expandFrom = Alignment.Top,
                                                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                                ),
                                                exit = fadeOut(
                                                    animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
                                                ) + shrinkVertically(
                                                    shrinkTowards = Alignment.Top,
                                                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                                                )
                                            ) {
                                                Box(Modifier.padding(top = 20.dp)) {
                                                    TextButton(
                                                        onClick = {
                                                            scope.launch {
                                                                sheetState.expand()
                                                            }
                                                        },
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        SwipeUpSettingsHint(animationsEnabled = animationsEnabled)
                                                    }
                                                }
                                            }
                                        }

                                        SettingsGroup(title = "Power management") {
                                            // AsteroidsParts: filled battery-saver preference card
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(28.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                    .toggleable(
                                                        value = batterySaver,
                                                        role = Role.Switch,
                                                        onValueChange = onBatterySaverChange
                                                    )
                                                    .heightIn(min = 98.dp)
                                                    .padding(horizontal = 20.dp, vertical = 20.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "Follow battery saver",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = "Turn off Glyph lights when battery saver is enabled",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Switch(
                                                    checked = batterySaver,
                                                    onCheckedChange = null
                                                )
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
private fun SwipeUpSettingsHint(animationsEnabled: Boolean) {
    // AsteroidsParts: Animated compact-sheet expansion hint.
    // The text and button stay fixed; only this decorative arrow gently glides.
    val arrowOffset: Float
    val arrowAlpha: Float
    if (animationsEnabled) {
        val motion = rememberInfiniteTransition(label = "Glyph swipe-up hint")
        val lift by motion.animateFloat(
            initialValue = 2f,
            targetValue = -3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "Chevron rises"
        )
        val opacity by motion.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "Chevron glow"
        )
        arrowOffset = lift
        arrowAlpha = opacity
    } else {
        // Respect the same Android animation setting as Glyph Awakening.
        arrowOffset = 0f
        arrowAlpha = 1f
    }

    val arrowColor = LocalContentColor.current
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(
            modifier = Modifier
                .size(18.dp)
                .offset(y = arrowOffset.dp)
                .alpha(arrowAlpha)
        ) {
            val width = size.width
            val height = size.height
            val stroke = 1.9.dp.toPx()
            // A purposeful swipe-up arrow instead of a platform-dependent glyph.
            drawLine(
                color = arrowColor,
                start = Offset(width * 0.23f, height * 0.48f),
                end = Offset(width * 0.50f, height * 0.21f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = arrowColor,
                start = Offset(width * 0.50f, height * 0.21f),
                end = Offset(width * 0.77f, height * 0.48f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = arrowColor,
                start = Offset(width * 0.50f, height * 0.23f),
                end = Offset(width * 0.50f, height * 0.82f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
        Spacer(Modifier.width(7.dp))
        Text("Swipe up for more settings")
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
            painter = painterResource(id = category.iconRes),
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