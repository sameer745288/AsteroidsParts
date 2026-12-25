package dev.sam.asteroidsparts.features.assist.tour

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalog
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalogState
import dev.sam.asteroidsparts.features.assist.AssistAppSearchResult
import dev.sam.asteroidsparts.features.assist.AssistGesture
import dev.sam.asteroidsparts.features.assist.AssistGestureRow
import dev.sam.asteroidsparts.features.assist.AssistKeyArt
import dev.sam.asteroidsparts.features.assist.AssistKeyArtwork
import dev.sam.asteroidsparts.features.assist.AssistPickerTab
import dev.sam.asteroidsparts.features.assist.AssistPickerTabs
import dev.sam.asteroidsparts.features.assist.AssistPressMotion
import dev.sam.asteroidsparts.features.assist.AssistSegments
import dev.sam.asteroidsparts.features.assist.appRows
import dev.sam.asteroidsparts.features.assist.availableAssistFunctions
import dev.sam.asteroidsparts.features.assist.display
import dev.sam.asteroidsparts.features.assist.functionRows
import dev.sam.asteroidsparts.features.assist.summary
import dev.sam.asteroidsparts.ui.components.MainSwitchPreference
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import kotlinx.coroutines.delay

private const val AUTHOR_URL = "https://github.com/sameer745288"

/** What one page may see and change. */
internal class TourScope(
    val state: AssistTourState,
    val active: Boolean,
    val motionEnabled: Boolean,
    val catalog: LauncherAppCatalog<Bitmap>?,
    val apps: LauncherAppCatalogState?,
    val update: ((AssistTourState) -> AssistTourState) -> Unit,
)

@Composable
internal fun TourMeetPage(tour: TourScope) = TourPageLayout(AssistTourPage.Meet) {
    val highlight = if (tour.active && tour.motionEnabled) {
        rememberInfiniteTransition(label = "Assist Key highlight").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1_800, easing = LinearOutSlowInEasing)), label = "Assist Key highlight",
        )
    } else null
    AssistKeyArtwork(
        enabled = tour.state.practiceOn,
        description = stringResource(R.string.assist_tour_phone),
        highlight = { highlight?.value ?: 0f },
    )
    Spacer(Modifier.height(20.dp))
    MainSwitchPreference(
        title = stringResource(R.string.assist_master),
        checked = tour.state.practiceOn,
        onCheckedChange = { on -> tour.update { it.copy(practiceOn = on) } },
    )
    TourNote(stringResource(R.string.assist_tour_switch_note), Modifier.padding(start = 8.dp, top = 12.dp, end = 8.dp))
    Spacer(Modifier.height(28.dp))
    Column(Modifier.padding(horizontal = 8.dp)) {
        Text(stringResource(R.string.intro_project), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.intro_tagline), style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun TourGesturesPage(tour: TourScope) = TourPageLayout(AssistTourPage.Gestures) {
    val motion = remember { AssistPressMotion() }
    // Null until the key is used, true while a long press waits for its release.
    var holding by remember { mutableStateOf<Boolean?>(null) }
    // Counts ticked rows, so a tap on the key that is still being timed can't replace a newer tick.
    var rowChoices by remember { mutableIntStateOf(0) }
    val gesture = tour.state.gesture
    val action = tour.state.selected
    val (icon, fullColor) = rememberTourIcon(action, tour.catalog, tour.apps)
    LaunchedEffect(tour.active) { if (!tour.active) holding = null }
    AssistTourPreview(
        icon = icon, fullColorIcon = fullColor, motion = motion,
        description = stringResource(R.string.assist_tour_preview, gesture.label, tour.summary(gesture)),
        key = tourKeyPractice(
            active = tour.active, choice = rowChoices, motion = motion,
            onHold = { holding = true },
            onGesture = { pressed ->
                holding = false
                tour.update { it.copy(gesture = pressed) }
            },
        ),
    )
    Row(
        Modifier.padding(start = 8.dp, top = 16.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_intro_touch), contentDescription = null,
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(
            when (holding) {
                null -> stringResource(R.string.assist_tour_select_gesture)
                true -> stringResource(R.string.assist_tour_release)
                false -> stringResource(R.string.assist_tour_recognized, gesture.label)
            },
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    TourGestureRows(tour, Modifier.selectableGroup(), selected = { it == gesture }) { row ->
        rowChoices++
        holding = null
        tour.update { it.copy(gesture = row) }
    }
}

@Composable
internal fun TourActionPage(tour: TourScope) {
    val gesture = tour.state.gesture
    val action = tour.state.selected
    val tab = tour.state.tab
    val motion = remember { AssistPressMotion() }
    var presses by remember { mutableIntStateOf(0) }
    var showMessage by remember { mutableStateOf(false) }
    LaunchedEffect(tour.active, gesture, action, presses) {
        motion.reset()
        if (!tour.active || !tour.motionEnabled) return@LaunchedEffect
        if (presses == 0) delay(180)
        motion.play(gesture)
    }
    LaunchedEffect(tour.active, presses) {
        showMessage = tour.active && presses > 0
        if (showMessage) {
            delay(1_800)
            showMessage = false
        }
    }
    val title = gesture.label
    val header: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp)) {
            TourHeading(title, stringResource(AssistTourPage.Action.body))
            val (icon, fullColor) = rememberTourIcon(action, tour.catalog, tour.apps)
            AssistTourPreview(
                icon = icon, fullColorIcon = fullColor, motion = motion,
                description = stringResource(R.string.assist_tour_preview, title, tour.summary(gesture)),
                key = tourKeyClick(stringResource(R.string.assist_tour_try)) { if (tour.active) presses++ },
                message = if (showMessage) stringResource(R.string.assist_tour_pressed, tour.summary(gesture)) else null,
            )
            Spacer(Modifier.height(12.dp))
            AssistPickerTabs(tab) { chosen -> tour.update { it.copy(chosenTab = chosen) } }
        }
    }
    val resources = LocalContext.current.resources
    val functions = remember(resources) {
        availableAssistFunctions(
            systemActions = resources.getBoolean(R.bool.assist_system_actions_available),
            foregroundLaunch = resources.getBoolean(R.bool.assist_foreground_preview_available),
        )
    }
    val snapshot = (tour.apps as? LauncherAppCatalogState.Ready)?.snapshot
    // The tour lists every app. Searching stays in the real picker.
    val everyApp = remember(snapshot) { mutableStateOf(snapshot?.let { AssistAppSearchResult("", it.entries) }) }
    val noQuery = remember { mutableStateOf("") }
    val lists = AssistPickerTab.entries.map { rememberLazyListState() }
    val everything = rememberLazyListState()
    // The outer box takes the page's fixed size, so the inner one can be narrower on a wide screen.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(Modifier.widthIn(max = TourMaxWidth).fillMaxSize().semantics { paneTitle = title }) {
            // The artwork keeps its full size. When that leaves too little room, it scrolls with the list.
            val artwork = (maxWidth - 32.dp) / AssistKeyArt.ASPECT_RATIO
            val short = maxHeight < artwork + 90.dp * LocalDensity.current.fontScale + 64.dp + 180.dp
            Column(Modifier.fillMaxSize()) {
                if (!short) header()
                LazyColumn(
                    state = if (short) everything else lists[tab.ordinal],
                    modifier = Modifier.weight(1f).fillMaxWidth().selectableGroup(),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (short) item(key = "tour_header", contentType = "header") { header() }
                    if (tab == AssistPickerTab.Functions) {
                        functionRows(action, enabled = true, isAvailable = { true }, functions = functions,
                            onSelect = { choice -> tour.update { it.choose(choice) } })
                    } else {
                        item(key = "apps_gap", contentType = "gap") { Spacer(Modifier.height(6.dp)) }
                        val catalog = tour.catalog
                        val apps = tour.apps
                        if (catalog != null && apps != null) {
                            appRows(apps, catalog, everyApp, noQuery, action, enabled = true,
                                onSelect = { choice -> tour.update { it.choose(choice) } })
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TourSoundPage(tour: TourScope) = TourPageLayout(AssistTourPage.Sound) {
    val colors = MaterialTheme.colorScheme
    val motion = remember { AssistPressMotion() }
    var presses by remember { mutableIntStateOf(0) }
    LaunchedEffect(tour.active, presses) {
        motion.reset()
        if (tour.active && tour.motionEnabled && presses > 0) motion.play(AssistGesture.SINGLE)
    }
    val press = {
        if (tour.active) {
            presses++
            tour.update { it.cycleSound() }
        }
    }
    val mode = tour.state.soundMode
    val current = tourSoundModes[mode].display()
    val next = stringResource(when (tourSoundModes[(mode + 1) % tourSoundModes.size]) {
        BuiltInFunction.RINGER_VIBRATE -> R.string.assist_tour_try_vibrate
        BuiltInFunction.RINGER_SILENT -> R.string.assist_tour_try_silent
        else -> R.string.assist_tour_try_normal
    })
    val state = stringResource(R.string.assist_tour_sound_mode, stringResource(current.label))
    AssistTourPreview(
        icon = painterResource(current.icon), fullColorIcon = false, motion = motion,
        description = stringResource(
            R.string.assist_tour_preview, AssistGesture.SINGLE.label, stringResource(R.string.assist_cycle_sound)),
        key = tourKeyClick(next, press),
    )
    Text(stringResource(R.string.assist_sound), style = MaterialTheme.typography.titleSmall, color = colors.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 10.dp))
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clearAndSetSemantics {
            contentDescription = state
            liveRegion = LiveRegionMode.Polite
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tourSoundModes.forEachIndexed { index, function ->
            val display = function.display()
            val selected = index == mode
            Surface(
                Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(20.dp),
                color = if (selected) colors.primary else colors.settingsPreferenceBackground,
                contentColor = if (selected) colors.onPrimary else colors.onSurface,
            ) {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 18.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    Alignment.CenterHorizontally) {
                    Icon(painterResource(display.icon), contentDescription = null, Modifier.size(26.dp))
                    Text(stringResource(display.label), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    FilledTonalButton(
        onClick = press, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_assist_cycle), contentDescription = null, Modifier.size(22.dp))
        Text(next, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
        Icon(painterResource(R.drawable.ic_intro_forward), contentDescription = null, Modifier.size(20.dp))
    }
    TourNote(stringResource(R.string.assist_tour_sound_note), Modifier.fillMaxWidth().padding(top = 16.dp), TextAlign.Center)
}

@Composable
internal fun TourPocketPage(tour: TourScope) = TourPageLayout(AssistTourPage.Pocket) {
    val colors = MaterialTheme.colorScheme
    val state = tour.state
    SettingsGroup(stringResource(R.string.assist_mistouch_display)) {
        SwitchPreference(
            title = stringResource(R.string.assist_pocket_detection),
            summary = stringResource(R.string.assist_pocket_detection_summary),
            checked = state.pocketDetection, index = 0, count = 2,
            onCheckedChange = { on -> tour.update { it.copy(pocketDetection = on) } },
        )
        SwitchPreference(
            title = stringResource(R.string.assist_screen_off),
            summary = stringResource(R.string.assist_screen_off_summary),
            checked = state.screenOff, index = 1, count = 2,
            onCheckedChange = { on -> tour.update { it.copy(screenOff = on) } },
        )
    }
    Spacer(Modifier.height(8.dp))
    SettingsGroup(stringResource(R.string.assist_tour_pocket_try)) {
        AssistSegments(
            listOf(stringResource(R.string.assist_tour_clear), stringResource(R.string.assist_tour_covered)),
            current = if (state.covered) 1 else 0,
        ) { index -> tour.update { it.copy(covered = index == 1) } }
    }
    Spacer(Modifier.height(12.dp))
    val result = state.pressResult
    val ignored = result == TourPressResult.ScreenOffDisabled || result == TourPressResult.SensorCovered
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), color = colors.settingsPreferenceBackground) {
        Row(
            Modifier.padding(16.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                Modifier.size(44.dp), CircleShape,
                color = if (ignored) colors.surfaceContainerHighest else colors.primaryContainer,
                contentColor = if (ignored) colors.onSurfaceVariant else colors.onPrimaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(if (ignored) R.drawable.ic_assist_block else R.drawable.ic_assist_flashlight_on),
                        contentDescription = null, Modifier.size(24.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(if (ignored) R.string.assist_tour_press_ignored else R.string.assist_tour_press_works),
                    style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(when (result) {
                        TourPressResult.ScreenOffDisabled -> R.string.assist_tour_reason_screen_off
                        TourPressResult.SensorCovered -> R.string.assist_tour_reason_covered
                        TourPressResult.SensorClear -> R.string.assist_tour_reason_clear
                        TourPressResult.DetectionOff -> R.string.assist_tour_reason_detection_off
                    }),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
            }
        }
    }
    TourNote(stringResource(R.string.assist_tour_pocket_note), Modifier.fillMaxWidth().padding(top = 16.dp), TextAlign.Center)
}

@Composable
internal fun TourDonePage(tour: TourScope) = TourPageLayout(AssistTourPage.Done) {
    AssistKeyArtwork(enabled = true, description = stringResource(R.string.assist_tour_phone))
    SettingsGroup(stringResource(R.string.assist_gestures)) {
        TourGestureRows(tour) { row -> tour.update { it.edit(row) } }
    }
    TourNote(stringResource(R.string.intro_credit), Modifier.padding(start = 8.dp, top = 12.dp, end = 8.dp, bottom = 6.dp))
    TourAuthorChip(Modifier.padding(start = 8.dp))
}

@Composable
private fun TourGestureRows(
    tour: TourScope,
    modifier: Modifier = Modifier,
    selected: ((AssistGesture) -> Boolean)? = null,
    onClick: (AssistGesture) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AssistGesture.entries.forEachIndexed { index, gesture ->
            AssistGestureRow(
                gesture = gesture, summary = tour.savedSummary(gesture), enabled = true,
                index = index, count = AssistGesture.entries.size,
                selected = selected?.invoke(gesture), onClick = { onClick(gesture) },
            )
        }
    }
}

@Composable
private fun TourScope.savedSummary(gesture: AssistGesture) =
    state.choice(gesture).summary(apps ?: LauncherAppCatalogState.Loading)

/** Includes the unconfirmed choice of the gesture being edited. */
@Composable
private fun TourScope.summary(gesture: AssistGesture) =
    (if (gesture == state.gesture) state.selected else state.choice(gesture))
        .summary(apps ?: LauncherAppCatalogState.Loading)

@Composable
private fun TourPageLayout(page: AssistTourPage, content: @Composable ColumnScope.() -> Unit) {
    val title = stringResource(page.title)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).semantics { paneTitle = title },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = TourMaxWidth).fillMaxWidth().padding(horizontal = 16.dp)) {
            TourHeading(title, stringResource(page.body))
            content()
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun TourHeading(title: String, body: String) {
    Column(Modifier.padding(horizontal = 8.dp).padding(top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TourNote(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, textAlign = align,
        color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun TourAuthorChip(modifier: Modifier) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.intro_author_link)
    Surface(
        onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, AUTHOR_URL.toUri()))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.intro_no_browser, Toast.LENGTH_LONG).show()
            }
        },
        shape = CircleShape, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer,
        border = BorderStroke(1.dp, colors.outline),
        modifier = modifier.semantics { contentDescription = description; role = Role.Button },
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.intro_author), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.clearAndSetSemantics {})
            Icon(painterResource(R.drawable.ic_intro_external), contentDescription = null, Modifier.size(18.dp))
        }
    }
}
