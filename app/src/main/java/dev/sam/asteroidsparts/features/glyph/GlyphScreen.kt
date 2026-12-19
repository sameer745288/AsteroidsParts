package dev.sam.asteroidsparts.features.glyph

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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import dev.sam.asteroidsparts.ui.theme.settingsMasterOffContent
import dev.sam.asteroidsparts.ui.theme.settingsMasterOn
import dev.sam.asteroidsparts.ui.theme.settingsMasterOnContent
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsSheetPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSheetBackground
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.alerts.AlertCategory
import dev.sam.asteroidsparts.features.glyph.alerts.CallsNotificationsScreen
import dev.sam.asteroidsparts.features.glyph.animations.AutoGeneratorScreen
import dev.sam.asteroidsparts.features.glyph.audio.MusicAudioScreen
import dev.sam.asteroidsparts.features.glyph.charging.ChargingProgressScreen
import dev.sam.asteroidsparts.features.glyph.charging.ChargingScreen
import dev.sam.asteroidsparts.features.glyph.charging.ProgressScreen
import dev.sam.asteroidsparts.features.glyph.components.GlyphDevicePreview
import dev.sam.asteroidsparts.features.glyph.components.GlyphPreviewLevels
import dev.sam.asteroidsparts.features.glyph.components.glyphPreviewIntensity
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.glyphGeneratedPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import dev.sam.asteroidsparts.features.glyph.gestures.FlipToGlyphScreen
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphTorchState
import dev.sam.asteroidsparts.features.glyph.controller.description
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.schedule.ScheduleGlyphScreen
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsBackButton
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.preferenceShape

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
        "Generate Glyph animations from local audio",
        R.drawable.ic_glyph_generator
    )
)


@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
fun GlyphScreen(onBack: () -> Unit) {

    val context = LocalContext.current.applicationContext
    val repository = remember(context) { GlyphSettingsRepository.get(context) }
    // Start observing runtime policy before any preview can be requested.
    remember(context) { GlyphController.get(context) }
    val state by repository.state.collectAsState()

    when (val loaded = state) {
        is GlyphSettingsState.Ready -> GlyphScreenContent(loaded.settings, repository, onBack)
        else -> SettingsPage(title = "Glyph interface", onBack = onBack) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (loaded == GlyphSettingsState.Loading) {
                    CircularProgressIndicator()
                } else {
                    Text("Unable to read Glyph settings. Retrying…",
                        modifier = Modifier.padding(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlyphScreenContent(
    settings: GlyphSettings,
    repository: GlyphSettingsRepository,
    onBack: () -> Unit,
) {
    val navigation = LocalGlyphNavigation.current
    val glyphEnabled = settings.enabled
    val brightness = settings.brightness
    val section = navigation.value("category")

    // Play the cinematic entrance only the first time this Glyph screen opens.
    var overviewEntrancePlayed by rememberSaveable { mutableStateOf(false) }

    if (section == null) {
        val sheetState = rememberStandardBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
            skipHiddenState = true
        )

        GlyphOverview(
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            brightnessLevel = settings.brightnessLevel,
            batterySaver = settings.batterySaver,
            sheetState = sheetState,
            playEntrance = !overviewEntrancePlayed,
            onEntranceFinished = { overviewEntrancePlayed = true },
            onGlyphChange = { value -> repository.submit { it.copy(enabled = value) } },
            onBrightnessChange = { value -> repository.submit { it.copy(brightnessLevel = value) } },
            onBatterySaverChange = { value -> repository.submit { it.copy(batterySaver = value) } },
            onCategoryClick = { navigation.open("category", it) },
            onBack = onBack
        )
    } else {
        when (section) {
            "Calls", "Notifications" -> CallsNotificationsScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                category = if (section == "Calls") AlertCategory.Calls else AlertCategory.Notifications,
                onBack = onBack
            )
            "Charging" -> ChargingScreen(settings, repository, onBack)
            "Progress" -> ProgressScreen(settings, repository, onBack)
            "Charging & progress" -> ChargingProgressScreen(settings, repository, onBack)
            "Music & audio" -> MusicAudioScreen(settings, repository, onBack)
            "Schedules" -> ScheduleGlyphScreen(onBack)
            "Auto Generator" -> AutoGeneratorScreen(glyphEnabled, brightness, onBack)
            "Flip to Glyph" -> FlipToGlyphScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                enabled = settings.flipToGlyphEnabled,
                onEnabledChange = { value -> repository.submit { it.copy(flipToGlyphEnabled = value) } },
                onBack = onBack
            )
            else -> SettingsPage(title = "Glyph interface", onBack = onBack) { padding ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text("This settings section is unavailable.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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
    val controller = remember(context) { GlyphController.get(context) }
    val torch by controller.torchState.collectAsState(initial = GlyphTorchState.BLOCKED)

    // Respect the Android system's animator-duration setting.
    val animationsEnabled = remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) > 0f
    }
    val animateEntrance = playEntrance && animationsEnabled
    val settledBrightness = glyphPreviewIntensity(glyphEnabled, brightness)

    // The idle artwork already shows the saved brightness. A separate visual-only
    // halo makes Torch transitions visible even at maximum brightness.
    val torchGlow by animateFloatAsState(
        targetValue = if (torch == GlyphTorchState.ON) settledBrightness else 0f,
        animationSpec = tween(if (animationsEnabled) 250 else 0),
        label = "Glyph Torch glow"
    )
    val phoneInteractions = remember { MutableInteractionSource() }
    val phonePressed by phoneInteractions.collectIsPressedAsState()
    val phoneScale by animateFloatAsState(
        targetValue = if (phonePressed && animationsEnabled) 0.985f else 1f,
        animationSpec = tween(if (animationsEnabled) 120 else 0),
        label = "Glyph phone press"
    )
    var torchHintShown by rememberSaveable { mutableStateOf(false) }
    var torchMessage by remember { mutableStateOf<String?>(null) }
    var messageRevision by remember { mutableIntStateOf(0) }
    var previousTorch by remember { mutableStateOf<GlyphTorchState?>(null) }

    fun showTorchMessage(message: String) {
        torchMessage = message
        messageRevision++
    }

    fun torchMessageFor(state: GlyphTorchState): String = when (state) {
        GlyphTorchState.ON -> if (controller.torchPreviewOnly) "Glyph torch on · Preview only" else "Glyph torch on"
        GlyphTorchState.PAUSED -> "Glyph torch paused"
        GlyphTorchState.OFF -> "Glyph torch off"
        GlyphTorchState.BLOCKED -> "Glyph torch unavailable"
    }

    // Observe the shared controller rather than guessing the result of a toggle.
    // This also covers Quick Settings, call preemption and automatic expiry.
    LaunchedEffect(torch) {
        val previous = previousTorch
        previousTorch = torch
        if (previous != null && previous != torch) {
            when {
                torch.requested -> showTorchMessage(torchMessageFor(torch))
                previous.requested -> showTorchMessage("Glyph torch off")
            }
        }
    }
    LaunchedEffect(messageRevision) {
        if (torchMessage != null) {
            delay(1500)
            torchMessage = null
        }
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
    var hardwareReplay by remember { mutableStateOf(false) }
    val awakening = remember(settledBrightness) {
        GlyphGeneratedPatterns.awakening(settledBrightness) { FastOutSlowInEasing.transform(it) }
    }
    // Explicit foreground replay only. The automatic entrance stays visual-only.
    val awakeningFrame = glyphGeneratedPreviewFrame(
        hardwareReplay,
        glyphEnabled && entranceComplete && animationsEnabled && !torch.requested,
        brightness, awakening
    ) { hardwareReplay = false }

    LaunchedEffect(torch.requested) {
        if (torch.requested) hardwareReplay = false
    }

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

    BackHandler(
        enabled = expanded && sheetState.hasPartiallyExpandedState
    ) {
        handleBack()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.settingsPageBackground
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
                    SettingsBackButton(onClick = { handleBack() })
                },
                actions = { dev.sam.asteroidsparts.features.glyph.runtime.RuntimePermissionsAction() },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.settingsPageBackground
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

                // Reserve a small status area without shifting the normal centered
                // artwork when there is already sufficient headroom.
                val statusHeight = minOf(44.dp, heroHeight * 0.25f)
                val sideGutter = if (maxWidth >= 176.dp) 128.dp else 40.dp
                val deviceHeight = minOf(
                    heroHeight - statusHeight - 12.dp,
                    420.dp,
                    (maxWidth - sideGutter).coerceAtLeast(1.dp) * (254f / 120f)
                ).coerceAtLeast(1.dp)
                val deviceTop = maxOf(statusHeight, (heroHeight - deviceHeight) / 2f)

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
                        contentAlignment = Alignment.TopCenter
                    ) {
                        GlyphDevicePreview(
                            enabled = glyphEnabled,
                            brightness = brightness,
                            previewHeight = deviceHeight,
                            // The original choreography peaks visually at white, then settles.
                            // Physical intensity remains capped by the selected brightness level.
                            levels = if (torch == GlyphTorchState.ON) GlyphPreviewLevels(
                                upperLeft = settledBrightness,
                                right = settledBrightness,
                                lowerLeft = settledBrightness
                            ) else awakeningFrame?.toPreviewLevels(1f) ?: GlyphPreviewLevels(
                                upperLeft = upperLeft.value,
                                right = right.value,
                                lowerLeft = lowerLeft.value
                            ),
                            torchGlow = torchGlow,
                            modifier = Modifier
                                .offset(y = deviceTop)
                                .graphicsLayer {
                                    alpha = phoneOpacity.value
                                    scaleX = phoneScale
                                    scaleY = phoneScale
                                }
                                .clip(RoundedCornerShape(deviceHeight * (14f / 254f)))
                                .semantics {
                                    contentDescription = "Glyph phone preview"
                                    stateDescription = torch.description(controller.torchPreviewOnly)
                                }
                                .combinedClickable(
                                    enabled = entranceComplete,
                                    interactionSource = phoneInteractions,
                                    indication = ripple(),
                                    role = Role.Button,
                                    onClickLabel = if (torch.requested) "Glyph Torch status" else "Replay Glyph awakening",
                                    onLongClickLabel = if (torch.requested) "Turn off Glyph Torch" else "Turn on Glyph Torch",
                                    onLongClick = {
                                        torchHintShown = true
                                        if (torch == GlyphTorchState.BLOCKED) {
                                            showTorchMessage("Glyph torch unavailable")
                                        } else {
                                            controller.toggleTorch()
                                        }
                                    },
                                    onClick = {
                                        if (torch.requested) {
                                            showTorchMessage(torchMessageFor(torch))
                                        } else {
                                            if (!torchHintShown && torch != GlyphTorchState.BLOCKED) {
                                                torchHintShown = true
                                                showTorchMessage("Long press to toggle Glyph torch")
                                            }
                                            if (glyphEnabled && animationsEnabled) hardwareReplay = !hardwareReplay
                                            else previewReplay++
                                        }
                                    }
                                )
                        )
                        // Keep the message outside the artwork's gesture target.
                        // Its appearance never moves the phone or the bottom sheet.
                        Box(
                            modifier = Modifier.fillMaxWidth().height(deviceTop),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = torchMessage != null && entranceComplete,
                                enter = fadeIn(tween(if (animationsEnabled) 180 else 0)) +
                                    slideInVertically(tween(if (animationsEnabled) 180 else 0)) { -it / 4 },
                                exit = fadeOut(tween(if (animationsEnabled) 180 else 0))
                            ) {
                                // Retain text for the exit transition.
                                var displayedMessage by remember { mutableStateOf(torchMessage.orEmpty()) }
                                LaunchedEffect(torchMessage) {
                                    torchMessage?.let { displayedMessage = it }
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = colors.secondaryContainer,
                                    contentColor = colors.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                        .semantics { liveRegion = LiveRegionMode.Polite }
                                ) {
                                    Text(
                                        text = displayedMessage,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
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
                            sheetContainerColor = colors.settingsSheetBackground,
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
                                                    .background(MaterialTheme.colorScheme.settingsSheetPreferenceBackground)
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

                                        dev.sam.asteroidsparts.features.glyph.runtime.RuntimeStatus()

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
    val masterColor = if (enabled) colors.settingsMasterOn else colors.settingsSheetPreferenceBackground
    val masterContentColor = if (enabled) colors.settingsMasterOnContent else colors.settingsMasterOffContent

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
                    }
                )
            }
        }

        // Rounded brightness control.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.settingsSheetPreferenceBackground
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
            .background(colors.settingsSheetPreferenceBackground)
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