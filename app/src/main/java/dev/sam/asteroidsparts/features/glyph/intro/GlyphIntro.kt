package dev.sam.asteroidsparts.features.glyph.intro

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.components.rememberAnimationsEnabled
import dev.sam.asteroidsparts.ui.components.SettingsBackButton
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground

/** Raise this only when everyone should see the introduction again. */
internal const val GLYPH_INTRO_VERSION = 1

/** [scene] is what stays on screen between pages. Controls and More share one dashboard. */
internal enum class IntroPage(val title: Int, val body: Int, val scene: Int) {
    Meet(R.string.intro_meet_title, R.string.intro_meet_body, 0),
    Torch(R.string.intro_torch_title, R.string.intro_torch_body, 1),
    Controls(R.string.intro_light_title, R.string.intro_light_body, 2),
    More(R.string.intro_more_title, R.string.intro_more_body, 2),
    Preview(R.string.intro_preview_title, R.string.intro_preview_body, 3),
    Done(R.string.intro_done_title, R.string.intro_done_body, 4);

    val next get() = entries.getOrNull(ordinal + 1)
    val previous get() = entries.getOrNull(ordinal - 1)
}

/**
 * The first-visit introduction. Everything the user changes here is temporary: it never writes a
 * setting, opens the LEDs, asks for a permission or starts a service. [onFinish] is the only result.
 * Back on the first page is left to the system, so predictive back shows the previous screen.
 */
@Composable
internal fun GlyphIntro(onFinish: () -> Unit, onLeave: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(IntroPage.Meet) }
    var entrancePlayed by rememberSaveable { mutableStateOf(false) }
    var lightsOn by rememberSaveable { mutableStateOf(true) }
    var level by rememberSaveable { mutableIntStateOf(1) }
    var batterySaver by rememberSaveable { mutableStateOf(false) }
    val animationsEnabled = rememberAnimationsEnabled()
    fun back() {
        page.previous?.let { page = it } ?: onLeave()
    }
    BackHandler(enabled = page.previous != null, onBack = ::back)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.settingsPageBackground) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IntroTopBar(page, onBack = ::back, onSkip = { page = IntroPage.Done })
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val viewport = maxHeight
                AnimatedContent(
                    targetState = page.scene,
                    transitionSpec = { introTransition(animationsEnabled, targetState > initialState) },
                    label = "Introduction page"
                ) { scene ->
                    // A page on its way out keeps its last content but is no longer active.
                    val active = scene == page.scene
                    when (scene) {
                        0 -> MeetPage(viewport, play = !entrancePlayed && animationsEnabled) { entrancePlayed = true }
                        1 -> TorchPage(viewport, active, animationsEnabled)
                        2 -> DashboardPage(
                            viewport = viewport,
                            page = if (page == IntroPage.More || page == IntroPage.Preview) IntroPage.More else IntroPage.Controls,
                            active = active,
                            animationsEnabled = animationsEnabled,
                            lightsOn = lightsOn, onLightsChange = { lightsOn = it },
                            level = level, onLevelChange = { level = it },
                            batterySaver = batterySaver, onBatterySaverChange = { batterySaver = it },
                            onCalls = { if (active) page = IntroPage.Preview }
                        )
                        3 -> PreviewPage(viewport, active)
                        else -> DonePage(viewport)
                    }
                }
            }
            IntroProgress(page, animationsEnabled)
            Button(
                onClick = { page.next?.let { page = it } ?: onFinish() },
                modifier = Modifier.widthIn(max = IntroMaxWidth).fillMaxWidth()
                    .padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 20.dp).heightIn(min = 56.dp)
            ) {
                Text(
                    stringResource(when (page) {
                        IntroPage.Meet -> R.string.intro_get_started
                        IntroPage.Done -> R.string.intro_explore
                        else -> R.string.intro_continue
                    }),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.width(10.dp))
                Icon(painterResource(R.drawable.ic_intro_forward), contentDescription = null, Modifier.size(20.dp))
            }
        }
    }
}

internal val IntroMaxWidth = 480.dp

private fun introTransition(animated: Boolean, forward: Boolean): ContentTransform =
    if (!animated) EnterTransition.None togetherWith ExitTransition.None
    else (fadeIn(tween(260, delayMillis = 60)) +
        slideInHorizontally(tween(320)) { if (forward) it / 12 else -it / 12 }) togetherWith fadeOut(tween(120))

/** The label stays centered whether or not Back and Skip are there. */
@Composable
private fun IntroTopBar(page: IntroPage, onBack: () -> Unit, onSkip: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp)) {
        if (page.previous != null) {
            Box(Modifier.align(Alignment.CenterStart)) { SettingsBackButton(onBack) }
        }
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(9.sp, MaterialTheme.typography.labelLarge.fontSize),
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 80.dp)
        )
        if (page.next != null) {
            TextButton(onSkip, Modifier.align(Alignment.CenterEnd).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.intro_skip), maxLines = 1)
            }
        }
    }
}

@Composable
private fun IntroProgress(page: IntroPage, animationsEnabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.intro_progress, page.ordinal + 1, IntroPage.entries.size)
    Row(
        Modifier.padding(top = 12.dp).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (item in IntroPage.entries) {
            val selected = item == page
            val width by animateDpAsState(if (selected) 24.dp else 6.dp,
                tween(if (animationsEnabled) 240 else 0), label = "Introduction progress width")
            val color by animateColorAsState(if (selected) colors.primary else colors.outlineVariant,
                tween(if (animationsEnabled) 240 else 0), label = "Introduction progress color")
            Box(Modifier.size(width, 6.dp).background(color, CircleShape))
        }
    }
}

/** One scrolling column per page. It fills [viewport] so short pages keep the same top edge. */
@Composable
internal fun IntroPageLayout(
    page: IntroPage,
    viewport: Dp,
    illustration: @Composable ColumnScope.() -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {}
) {
    val title = stringResource(page.title)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewport)
            .semantics { paneTitle = title },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = IntroMaxWidth).fillMaxWidth().padding(horizontal = 20.dp)) {
            illustration()
            Spacer(Modifier.height(20.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() })
            Spacer(Modifier.height(8.dp))
            Text(stringResource(page.body), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp))
            extra()
            Spacer(Modifier.height(12.dp))
        }
    }
}
