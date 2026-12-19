package dev.sam.asteroidsparts.features.glyph.intro

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.components.FollowBatterySaverPreference
import dev.sam.asteroidsparts.features.glyph.components.GlyphCategoryRow
import dev.sam.asteroidsparts.features.glyph.components.GlyphDevicePreview
import dev.sam.asteroidsparts.features.glyph.components.GlyphQuickControls
import dev.sam.asteroidsparts.features.glyph.components.GlyphSheetHandle
import dev.sam.asteroidsparts.features.glyph.components.SwipeUpSettingsHint
import dev.sam.asteroidsparts.features.glyph.components.glyphCategories
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsSheetBackground
import kotlinx.coroutines.launch

/** Pages three and four. One instance serves both, so nothing but the text and hint can move. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardPage(
    viewport: Dp,
    page: IntroPage,
    active: Boolean,
    animationsEnabled: Boolean,
    lightsOn: Boolean, onLightsChange: (Boolean) -> Unit,
    level: Int, onLevelChange: (Int) -> Unit,
    batterySaver: Boolean, onBatterySaverChange: (Boolean) -> Unit,
    onCalls: () -> Unit
) {
    val sheet = rememberStandardBottomSheetState(SheetValue.PartiallyExpanded, skipHiddenState = true)
    val scope = rememberCoroutineScope()
    val expandable = page == IntroPage.More
    val expanded = sheet.targetValue == SheetValue.Expanded
    // Declared after the tour's own handler, so an open panel closes before the page changes.
    BackHandler(enabled = active && expanded) { scope.launch { sheet.partialExpand() } }
    LaunchedEffect(expandable) { if (!expandable) sheet.partialExpand() }

    IntroPageLayout(page, viewport, illustration = {
        DashboardPreview(
            // Leaves the two-line text visible on an ordinary phone; shorter screens scroll.
            height = (viewport - 148.dp).coerceIn(400.dp, 520.dp),
            // On a short screen the title matters more than a picture of the top bar.
            showHeader = viewport >= 520.dp,
            sheet = sheet, expandable = expandable, animationsEnabled = animationsEnabled,
            lightsOn = lightsOn, onLightsChange = onLightsChange,
            level = level, onLevelChange = onLevelChange,
            batterySaver = batterySaver, onBatterySaverChange = onBatterySaverChange,
            onToggleSheet = { scope.launch { if (expanded) sheet.partialExpand() else sheet.expand() } },
            onCalls = onCalls
        )
    })
}

/** The overview's layout and controls at their real size, inside one rounded card. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardPreview(
    height: Dp, showHeader: Boolean,
    sheet: SheetState, expandable: Boolean, animationsEnabled: Boolean,
    lightsOn: Boolean, onLightsChange: (Boolean) -> Unit,
    level: Int, onLevelChange: (Int) -> Unit,
    batterySaver: Boolean, onBatterySaverChange: (Boolean) -> Unit,
    onToggleSheet: () -> Unit, onCalls: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    // The panel's edge follows what it has to show, so larger text grows the panel and the card.
    var controlsHeight by remember { mutableStateOf(0.dp) }
    val headerHeight = if (showHeader) 56.dp else 0.dp
    val phoneTop = if (showHeader) 4.dp else 12.dp
    val peek = if (controlsHeight == 0.dp) 288.dp else controlsHeight + 8.dp
    val cardHeight = maxOf(height, headerHeight + peek + 112.dp)
    val hero = cardHeight - headerHeight - peek
    val expanded = sheet.targetValue == SheetValue.Expanded
    val scroll = rememberScrollState()
    LaunchedEffect(expanded) { if (!expanded) scroll.animateScrollTo(0) }

    Surface(
        Modifier.fillMaxWidth().height(cardHeight), RoundedCornerShape(32.dp),
        color = colors.settingsPageBackground, border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        BoxWithConstraints {
            // Wide enough to read, and always tall enough for the panel to cover its lower edge.
            val phoneHeight = minOf(minOf(maxWidth * .47f, 170.dp) * (254f / 120f), (hero - phoneTop) * 2.2f)
                .coerceAtLeast(hero + 40.dp)
            val phone = stringResource(R.string.intro_phone)
            if (showHeader) Row(
                Modifier.fillMaxWidth().height(headerHeight).padding(horizontal = 20.dp).clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { SettingsArrow(back = true) }
                Text(stringResource(R.string.intro_dashboard_title), style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(12.sp, MaterialTheme.typography.titleLarge.fontSize))
            }
            GlyphDevicePreview(
                enabled = lightsOn,
                brightness = remember(level) { GlyphSettings(brightnessLevel = level).brightness },
                previewHeight = phoneHeight,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = headerHeight + phoneTop)
                    .wrapContentSize(Alignment.TopCenter, unbounded = true)
                    .clip(RoundedCornerShape(phoneHeight * (14f / 254f)))
                    .semantics { contentDescription = phone }
            )
            BottomSheetScaffold(
                scaffoldState = rememberBottomSheetScaffoldState(sheet),
                containerColor = Color.Transparent,
                sheetContainerColor = colors.settingsSheetBackground,
                sheetContentColor = colors.onSurface,
                sheetPeekHeight = peek,
                sheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                sheetTonalElevation = 0.dp, sheetShadowElevation = 0.dp,
                sheetDragHandle = null,
                sheetSwipeEnabled = expandable,
                sheetContent = {
                    Column(Modifier.fillMaxWidth().height(cardHeight - headerHeight - hero * .12f)) {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll, enabled = expandable && expanded)
                        ) {
                            Column(Modifier.fillMaxWidth().onSizeChanged {
                                // The hint leaves while the panel is open; keep the closed size.
                                if (!expanded) with(density) {
                                    controlsHeight = maxOf(controlsHeight, it.height.toDp())
                                }
                            }) {
                                GlyphSheetHandle(expanded, onToggleSheet.takeIf { expandable })
                                Column(Modifier.padding(horizontal = 12.dp)) {
                                    GlyphQuickControls(lightsOn, level, onLightsChange, onLevelChange)
                                    DashboardHint(expandable, expanded, lightsOn, animationsEnabled, onToggleSheet)
                                }
                            }
                            if (expandable) {
                                Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SettingsGroup(stringResource(R.string.intro_more_power)) {
                                        FollowBatterySaverPreference(batterySaver, onBatterySaverChange)
                                    }
                                    SettingsGroup(stringResource(R.string.intro_more_personalization)) {
                                        GlyphCategoryRow(glyphCategories.first(), index = 0, count = 1, onClick = onCalls)
                                    }
                                }
                            }
                        }
                    }
                }
            ) {}
        }
    }
}

/** The same slot on both pages; only its content differs. */
@Composable
private fun DashboardHint(
    expandable: Boolean, expanded: Boolean, lightsOn: Boolean, animationsEnabled: Boolean, onExpand: () -> Unit
) {
    val duration = if (animationsEnabled) 180 else 0
    AnimatedVisibility(
        visible = !expanded,
        enter = fadeIn(tween(duration)) + expandVertically(tween(duration), expandFrom = Alignment.Top),
        exit = fadeOut(tween(duration)) + shrinkVertically(tween(duration), shrinkTowards = Alignment.Top)
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            val adjust = stringResource(if (lightsOn) R.string.intro_light_hint else R.string.intro_light_hint_off)
            // The hint of the other page is measured but unseen, so wrapped text cannot resize the card.
            val unseen = Modifier.alpha(0f).clearAndSetSemantics {}
            val inset = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            IntroHint(R.drawable.ic_intro_tune, adjust, (if (expandable) unseen else Modifier).then(inset))
            if (expandable) {
                TextButton(onExpand, Modifier.fillMaxWidth()) { SwipeUpSettingsHint(animationsEnabled) }
            } else {
                Box(unseen.then(inset)) { SwipeUpSettingsHint(animationsEnabled = false) }
            }
        }
    }
}
