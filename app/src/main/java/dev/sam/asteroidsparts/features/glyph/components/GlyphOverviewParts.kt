package dev.sam.asteroidsparts.features.glyph.components

import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.preferenceShape
import dev.sam.asteroidsparts.ui.theme.settingsMasterOffContent
import dev.sam.asteroidsparts.ui.theme.settingsMasterOn
import dev.sam.asteroidsparts.ui.theme.settingsMasterOnContent
import dev.sam.asteroidsparts.ui.theme.settingsSheetPreferenceBackground
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Parts of the Glyph overview that hold no live state. The overview drives them with saved
 * settings; the introduction drives the same parts with its own temporary values.
 */

internal data class GlyphCategory(
    val title: String,
    val summary: String,
    val iconRes: Int
)

internal val glyphCategories = listOf(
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

/** Respects the Android system's animator-duration setting. */
@Composable
internal fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
}

/** Visual-only choreography: A1 -> B1 -> A2, then the settled brightness. */
internal class GlyphLightSequence(initial: Float) {
    private val upperLeft = Animatable(initial)
    private val right = Animatable(initial)
    private val lowerLeft = Animatable(initial)

    val levels get() = GlyphPreviewLevels(upperLeft.value, right.value, lowerLeft.value)

    /** [settled] is 0 while Glyph lights are off. */
    suspend fun play(settled: Float) {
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
        settle(settled, if (settled > 0f) 190 else 290)
    }

    suspend fun settle(level: Float, durationMs: Int) = coroutineScope {
        launch { upperLeft.animateTo(level, tween(durationMs)) }
        launch { right.animateTo(level, tween(durationMs)) }
        launch { lowerLeft.animateTo(level, tween(durationMs)) }
        Unit
    }
}

/** The sheet's own handle, so its height is part of the sheet. A null [onClick] only draws it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlyphSheetHandle(expanded: Boolean, onClick: (() -> Unit)?) {
    Box(
        modifier = Modifier.fillMaxWidth().then(
            if (onClick == null) Modifier else Modifier.clickable(
                role = Role.Button,
                onClickLabel = if (expanded) "Collapse settings" else "Expand settings",
                onClick = onClick
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        BottomSheetDefaults.DragHandle()
    }
}

@Composable
internal fun FollowBatterySaverPreference(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    // AsteroidsParts: filled battery-saver preference card
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.settingsSheetPreferenceBackground)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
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
                text = "Turn off Glyph lights when Battery Saver is on.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null
        )
    }
}

@Composable
internal fun SwipeUpSettingsHint(animationsEnabled: Boolean) {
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
internal fun GlyphQuickControls(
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
internal fun GlyphCategoryRow(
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
