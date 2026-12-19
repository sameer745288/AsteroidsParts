package dev.sam.asteroidsparts.features.assist.tour

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalog
import dev.sam.asteroidsparts.features.assist.ASSIST_TOUR_VERSION
import dev.sam.asteroidsparts.features.assist.AssistGesture
import dev.sam.asteroidsparts.features.assist.AssistKeyScreen
import dev.sam.asteroidsparts.features.assist.AssistPickerTab
import dev.sam.asteroidsparts.features.assist.AssistSettingsModel
import dev.sam.asteroidsparts.features.assist.rememberMotionEnabled
import dev.sam.asteroidsparts.ui.components.SettingsBackButton
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground

/** The Assist Key entry: the tour on the first visit, then the settings. Gesture pickers don't come here. */
@Composable
internal fun AssistKeyEntry(
    model: AssistSettingsModel,
    onBack: () -> Unit,
    onGestureClick: (AssistGesture) -> Unit,
) {
    val needsTour by model.needsTour.collectAsStateWithLifecycle()
    // Keeps the settings loaded, so the overview is complete on its first frame.
    model.settings.collectAsStateWithLifecycle()
    // Set as soon as the tour ends, so the settings don't wait for the write or lose to a failed one.
    var finished by rememberSaveable { mutableStateOf(false) }
    when {
        finished || needsTour == false -> AssistKeyScreen(model, onBack, onGestureClick)
        needsTour == null -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.settingsPageBackground) {}
        else -> AssistTour(
            launcherApps = { model.launcherApps },
            onFinish = {
                finished = true
                model.editor.completeTour(ASSIST_TOUR_VERSION)
            },
            onLeave = onBack,
        )
    }
}

/**
 * The first-visit tour. Nothing here writes a setting, opens an app, uses hardware or asks for a
 * permission. Back on the first page is left to the system, so predictive back shows the last screen.
 */
@Composable
internal fun AssistTour(
    launcherApps: () -> LauncherAppCatalog<Bitmap>,
    onFinish: () -> Unit,
    onLeave: () -> Unit,
) {
    var tour by rememberSaveable(stateSaver = AssistTourState.Saver) { mutableStateOf(AssistTourState()) }
    val motionEnabled = rememberMotionEnabled()
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val goBack = { if (tour.canGoBack) tour = tour.back() else onLeave() }
    BackHandler(enabled = tour.canGoBack, onBack = goBack)

    // Loaded for the Apps tab or a chosen app, then kept for the rest of the tour.
    var keepApps by remember { mutableStateOf(false) }
    val needsApps = keepApps || tour.choices.any { it is ActionSpec.LaunchApp } ||
        (tour.page == AssistTourPage.Action && tour.tab == AssistPickerTab.Apps)
    if (needsApps) SideEffect { keepApps = true }
    val catalog = if (needsApps) launcherApps() else null
    val apps = catalog?.state?.collectAsStateWithLifecycle()?.value

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.settingsPageBackground) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TourTopBar(
                onBack = if (tour.canGoBack) goBack else null,
                onSkip = if (tour.page != AssistTourPage.Done && !tour.editing) ({ tour = tour.skip() }) else null,
            )
            AnimatedContent(
                targetState = tour.page,
                transitionSpec = { tourTransition(motionEnabled, targetState > initialState) },
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "Assist Key tour page",
            ) { page ->
                // A page on its way out stays visible for a moment but no longer reacts.
                val current = page == tour.page
                val scope = TourScope(
                    state = tour, active = current && resumed, motionEnabled = motionEnabled,
                    catalog = catalog, apps = apps,
                    update = { change -> if (page == tour.page) tour = change(tour) },
                )
                when (page) {
                    AssistTourPage.Meet -> TourMeetPage(scope)
                    AssistTourPage.Gestures -> TourGesturesPage(scope)
                    AssistTourPage.Action -> TourActionPage(scope)
                    AssistTourPage.Sound -> TourSoundPage(scope)
                    AssistTourPage.Pocket -> TourPocketPage(scope)
                    AssistTourPage.Done -> TourDonePage(scope)
                }
            }
            TourProgress(tour.page, motionEnabled)
            Button(
                onClick = { if (tour.page == AssistTourPage.Done) onFinish() else tour = tour.next() },
                modifier = Modifier.widthIn(max = TourMaxWidth).fillMaxWidth()
                    .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 20.dp).heightIn(min = 56.dp),
            ) {
                Text(
                    stringResource(when {
                        tour.editing -> R.string.assist_tour_done
                        tour.page == AssistTourPage.Meet -> R.string.intro_get_started
                        tour.page == AssistTourPage.Gestures -> R.string.assist_tour_choose_action
                        tour.page == AssistTourPage.Done -> R.string.assist_tour_explore
                        else -> R.string.intro_continue
                    }),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    painterResource(if (tour.editing) R.drawable.ic_intro_check else R.drawable.ic_intro_forward),
                    contentDescription = null, Modifier.size(20.dp),
                )
            }
        }
    }
}

internal val TourMaxWidth = 480.dp

private fun tourTransition(animated: Boolean, forward: Boolean): ContentTransform =
    if (!animated) EnterTransition.None togetherWith ExitTransition.None
    else (fadeIn(tween(260, delayMillis = 60)) +
        slideInHorizontally(tween(320)) { if (forward) it / 12 else -it / 12 }) togetherWith fadeOut(tween(120))

/** The label stays centered whether or not Back and Skip are there. */
@Composable
private fun TourTopBar(onBack: (() -> Unit)?, onSkip: (() -> Unit)?) {
    Box(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp)) {
        if (onBack != null) Box(Modifier.align(Alignment.CenterStart)) { SettingsBackButton(onBack) }
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(9.sp, MaterialTheme.typography.labelLarge.fontSize),
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 80.dp),
        )
        if (onSkip != null) {
            TextButton(onSkip, Modifier.align(Alignment.CenterEnd).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.intro_skip), maxLines = 1)
            }
        }
    }
}

@Composable
private fun TourProgress(page: AssistTourPage, animated: Boolean) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.intro_progress, page.ordinal + 1, AssistTourPage.entries.size)
    Row(
        Modifier.padding(top = 12.dp).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (item in AssistTourPage.entries) {
            val selected = item == page
            val duration = if (animated) 240 else 0
            val width by animateDpAsState(if (selected) 24.dp else 6.dp, tween(duration), label = "Tour progress width")
            val color by animateColorAsState(if (selected) colors.primary else colors.outlineVariant,
                tween(duration), label = "Tour progress color")
            Box(Modifier.size(width, 6.dp).background(color, CircleShape))
        }
    }
}
