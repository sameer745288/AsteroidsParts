package dev.sam.asteroidsparts.features.glyph.intro

import android.content.ActivityNotFoundException
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.components.GlyphDevicePreview
import dev.sam.asteroidsparts.features.glyph.components.GlyphLightSequence
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource
import dev.sam.asteroidsparts.features.glyph.engine.OnGlyphPreviewPause
import dev.sam.asteroidsparts.features.glyph.engine.glyphGeneratedPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.loadPattern
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val AUTHOR_URL = "https://github.com/sameer745288"

/** Room for the phone once the page's own text has been placed below it. */
private fun phoneHeight(viewport: Dp, text: Dp): Dp = (viewport - text).coerceIn(200.dp, 380.dp)

private fun Modifier.phoneShape(height: Dp) = clip(RoundedCornerShape(height * (14f / 254f)))

@Composable
private fun ProjectCredit() {
    HorizontalDivider(Modifier.padding(top = 20.dp, bottom = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.intro_project), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.intro_tagline), style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun MeetPage(viewport: Dp, play: Boolean, onPlayed: () -> Unit) {
    val animate = remember { play }
    val opacity = remember { Animatable(if (animate) 0f else 1f) }
    val lights = remember { GlyphLightSequence(if (animate) 0f else 1f) }
    val glow = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!animate) return@LaunchedEffect
        opacity.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        launch { glow.animateTo(1f, tween(530, delayMillis = 290)) }
        lights.play(1f)
        onPlayed()
    }
    val height = phoneHeight(viewport, 250.dp)
    IntroPageLayout(IntroPage.Meet, viewport, illustration = {
        LitPhone(height, Modifier.graphicsLayer { alpha = opacity.value }, lights, glow.value)
    }, extra = { ProjectCredit() })
}

@Composable
private fun ColumnScope.LitPhone(height: Dp, modifier: Modifier, lights: GlyphLightSequence, glow: Float) {
    val description = stringResource(R.string.intro_phone)
    GlyphDevicePreview(
        enabled = true, brightness = 1f, previewHeight = height,
        levels = lights.levels, torchGlow = glow,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 8.dp)
            .then(modifier).phoneShape(height).semantics { contentDescription = description }
    )
}

/** A picture of the torch: it never reaches GlyphController. */
@Composable
internal fun TorchPage(viewport: Dp, active: Boolean, animationsEnabled: Boolean) {
    var lit by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    OnGlyphPreviewPause { lit = false }
    LaunchedEffect(active) { if (!active) lit = false }
    val duration = if (animationsEnabled) 250 else 0
    val glow by animateFloatAsState(if (lit) 1f else 0f, tween(duration), label = "Introduction torch")
    val scale by animateFloatAsState(if (pressed && animationsEnabled) .985f else 1f, tween(120),
        label = "Introduction phone press")
    val haptics = LocalHapticFeedback.current
    val toggle by rememberUpdatedState({ if (active) lit = !lit })

    val phone = stringResource(R.string.intro_phone)
    val state = stringResource(if (lit) R.string.intro_torch_on else R.string.intro_torch_off)
    val action = stringResource(if (lit) R.string.intro_torch_turn_off else R.string.intro_torch_turn_on)
    val height = phoneHeight(viewport, 230.dp)
    IntroPageLayout(IntroPage.Torch, viewport, illustration = {
        GlyphDevicePreview(
            enabled = lit, brightness = 1f, previewHeight = height, torchGlow = glow,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 8.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .phoneShape(height)
                .semantics {
                    contentDescription = phone
                    stateDescription = state
                    role = Role.Button
                    // Services that cannot hold a press get the same action from an activation.
                    onClick(action) { toggle(); true }
                    onLongClick(action) { toggle(); true }
                }
                // A short or interrupted press, or the start of a scroll, changes nothing.
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            try { tryAwaitRelease() } finally { pressed = false }
                        },
                        onLongPress = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            toggle()
                        }
                    )
                }
        )
        IntroHint(R.drawable.ic_intro_touch,
            stringResource(if (lit) R.string.intro_torch_hint_on else R.string.intro_torch_hint),
            Modifier.align(Alignment.CenterHorizontally))
    })
}

@Composable
internal fun IntroHint(icon: Int, text: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Row(
        modifier.heightIn(min = 40.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** Default first; any other bundled call pattern if it cannot be read. */
private suspend fun loadIntroAnimation(context: android.content.Context): GlyphAnimation? = withContext(Dispatchers.IO) {
    val bundled = runCatching { context.assets.list("glyph/call").orEmpty().map { it.removeSuffix(".csv") } }
        .getOrDefault(emptyList())
    (listOf("Dolphin") + bundled).distinct().firstNotNullOfOrNull { name ->
        try {
            context.loadPattern(GlyphPreviewSource.resolve("call", name).path)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("GlyphIntro", "Unable to read call pattern $name", error)
            null
        }
    }
}

/** Screen only and silent, even while Glyph lights are off, scheduled off or used by a call. */
@Composable
internal fun PreviewPage(viewport: Dp, active: Boolean) {
    val context = LocalContext.current.applicationContext
    val animation by produceState<GlyphAnimation?>(null, context) { value = loadIntroAnimation(context) }
    var playing by remember { mutableStateOf(false) }
    val frame = animation?.let {
        glyphGeneratedPreviewFrame(playing && active, true, 1f, it, visualOnly = true, isolated = true) {
            playing = false
        }
    }
    IntroPageLayout(IntroPage.Preview, viewport, illustration = {
        Text(stringResource(R.string.intro_preview_calls), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 16.dp))
        GlyphOptionPreviewCard(
            illuminated = false, brightness = 1f, playing = playing, previewEnabled = animation != null,
            onPreview = { playing = !playing },
            levels = frame?.toPreviewLevels(1f)
        )
    })
}

@Composable
internal fun DonePage(viewport: Dp) {
    val colors = MaterialTheme.colorScheme
    val lights = remember { GlyphLightSequence(1f) }
    IntroPageLayout(IntroPage.Done, viewport, illustration = {
        LitPhone(phoneHeight(viewport, 400.dp), Modifier, lights, 1f)
        Surface(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).size(48.dp), CircleShape,
            color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_intro_check), contentDescription = null, Modifier.size(24.dp))
            }
        }
    }, extra = {
        ProjectCredit()
        Text(stringResource(R.string.intro_credit), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp))
        AuthorChip()
    })
}

@Composable
private fun AuthorChip() {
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
        shape = CircleShape,
        color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.semantics { contentDescription = description; role = Role.Button }
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.intro_author), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.clearAndSetSemantics {})
            Icon(painterResource(R.drawable.ic_intro_external), contentDescription = null, Modifier.size(18.dp))
        }
    }
}
