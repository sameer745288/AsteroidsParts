package dev.sam.asteroidsparts.features.glyph.gestures

import dev.sam.asteroidsparts.features.glyph.engine.glyphCardPreviewLevels
import android.content.res.AssetManager
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.data.FlipRingerMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.features.glyph.animations.GlyphAnimationPickerScreen
import dev.sam.asteroidsparts.features.glyph.components.GlyphDevicePreview
import dev.sam.asteroidsparts.features.glyph.components.GlyphPreviewLevels
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

private const val FLIP_ANIMATION_DEFAULT = "Default"
private const val FLIP_ANIMATION_NOTIFICATION =
    "Use notification animation (forwards-reverse)"

private val flipRingerModes = listOf(
    "Follow system",
    "Ring",
    "Vibrate",
    "Silent"
)

@Composable
fun FlipToGlyphScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context.applicationContext) { GlyphSettingsRepository.get(context) }
    val saved by repository.state.collectAsState()
    val config = (saved as? GlyphSettingsState.Ready)?.settings
    val playAnimation = config?.flipAnimationEnabled ?: false
    val animation = config?.flipPattern ?: FLIP_ANIMATION_NOTIFICATION
    val ringerMode = config?.flipRingerMode?.label ?: "Follow system"

    val navigation = LocalGlyphNavigation.current
    val showAnimationPicker = navigation.has("flip-pattern")
    var showRingerModePicker by remember { mutableStateOf(false) }

    // Reuse the same bundled notification CSV pattern list as the notification page.
    // Only expose Clover's Default flip option when flip.csv is actually present.
    val assets = LocalContext.current.assets
    val availablePatterns = remember(assets) { discoverFlipPatterns(assets) }

    val notificationPattern = config?.notificationPattern ?: "Sharp"
    if (showAnimationPicker) {
        GlyphAnimationPickerScreen(
            title = "Flip to Glyph animation",
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            selectedPattern = animation,
            bundledPatterns = availablePatterns,
            assetCategory = "flip",
            notificationPattern = notificationPattern,
            onApply = { selected ->
                repository.submit { it.copy(flipPattern = selected) }
                navigation.close()
            },
            onBack = { navigation.close() }
        )
        return
    }

    var playing by remember { mutableStateOf(false) }

    val previewLevels = glyphCardPreviewLevels(
        playing, glyphEnabled, brightness, category = "flip", pattern = animation, notificationPattern = notificationPattern,
        onFinished = { playing = false }
    )

    val featuresEnabled = glyphEnabled && enabled

    SettingsPage(title = "Flip to Glyph", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Keep the approved cropped-phone component and its dimensions.
            GlyphOptionPreviewCard(
                illuminated = glyphEnabled && (playing || enabled),
                levels = previewLevels,
                brightness = brightness,
                playing = playing,
                previewEnabled = glyphEnabled,
                onPreview = { playing = !playing }
            )

            SettingsGroup {
                SwitchPreference(
                    title = "Flip to Glyph",
                    summary = "Show Glyph lights when the phone is face down",
                    checked = enabled,
                    enabled = glyphEnabled,
                    onCheckedChange = onEnabledChange
                )
            }

            SettingsGroup(title = "Animation") {
                SwitchPreference(
                    title = "Play animation",
                    summary = "Show an animation once a flip is detected",
                    checked = playAnimation,
                    enabled = featuresEnabled,
                    index = 0,
                    count = 2,
                    onCheckedChange = { value -> repository.submit { it.copy(flipAnimationEnabled = value) } }
                )

                FlipChoicePreference(
                    title = "Flip to Glyph animation",
                    summary = animation,
                    enabled = featuresEnabled && playAnimation,
                    index = 1,
                    count = 2,
                    onClick = { navigation.open("flip-pattern") }
                )
            }

            SettingsGroup(title = "Ringer") {
                FlipChoicePreference(
                    title = "Ringer mode",
                    summary = ringerMode,
                    enabled = featuresEnabled,
                    index = 0,
                    count = 1,
                    onClick = { showRingerModePicker = true }
                )
            }

            if (!glyphEnabled) {
                Text(
                    text = "Turn on Glyph lights to use this feature.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            Text(
                text = "Flip detection runs when the Glyph monitoring service is active. Ringer changes require notification policy access.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }

    if (showRingerModePicker) {
        FlipChoiceDialog(
            title = "Ringer mode",
            options = flipRingerModes,
            selected = ringerMode,
            onSelect = { label ->
                val mode = FlipRingerMode.entries.first { it.label == label }
                repository.submit { it.copy(flipRingerMode = mode) }
            },
            onDismiss = { showRingerModePicker = false }
        )
    }
}

/**
 * Collect the same notification animations used by Clover for Flip to Glyph.
 * The user-facing names match the bundled CSV assets.
 */
private fun discoverFlipPatterns(assets: AssetManager): List<String> {
    fun walk(directory: String, depth: Int = 0): List<String> {
        if (depth > 8) return emptyList()
        val entries = runCatching { assets.list(directory).orEmpty() }
            .getOrDefault(emptyArray())
        return entries.flatMap { child ->
            val path = "$directory/$child"
            if (child.endsWith(".csv", ignoreCase = true)) {
                listOf(path)
            } else {
                walk(path, depth + 1)
            }
        }
    }

    val paths = walk("glyph")
    val notificationPatterns = paths
        .filter { path ->
            path.substringBeforeLast('/').split('/')
                .any { folder -> "notif" in folder.lowercase() }
        }
        .map { path -> path.substringAfterLast('/').substringBeforeLast('.') }
        .distinct()
        .sortedBy { it.lowercase() }

    val hasFlipCsv = paths.any { path ->
        path.substringAfterLast('/').equals("flip.csv", ignoreCase = true)
    }

    return buildList {
        add(FLIP_ANIMATION_NOTIFICATION)
        if (hasFlipCsv) add(FLIP_ANIMATION_DEFAULT)
        addAll(notificationPatterns)
    }.distinct()
}

@Composable
private fun FlipChoicePreference(
    title: String,
    summary: String,
    enabled: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(preferenceShape(index, count))
            .background(colors.settingsPreferenceBackground)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .heightIn(min = 76.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .alpha(if (enabled) 1f else 0.38f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }
        SettingsArrow()
    }
}

@Composable
private fun FlipChoiceDialog(
    title: String,
    options: List<String>,
    selected: String,
    supportingText: String? = null,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelect(option)
                                onDismiss()
                            }
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = option == selected,
                            onClick = null
                        )
                        Text(
                            text = option,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
                if (supportingText != null) {
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

/**
 * Reusable option-page preview: the full-sized artwork is drawn behind
 * a clipped card so only the upper portion of the device is visible.
 * No modifications to the approved GlyphDevicePreview geometry.
 */
@Composable
fun GlyphOptionPreviewCard(
    illuminated: Boolean,
    brightness: Float,
    playing: Boolean,
    previewEnabled: Boolean,
    onPreview: () -> Unit,
    levels: GlyphPreviewLevels? = null,
    levelsProvider: (() -> GlyphPreviewLevels?)? = null,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.settingsPreferenceBackground
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(232.dp)
                .clipToBounds()
        ) {
            val phoneHeight = minOf(384.dp, maxWidth * 0.52f * (343.99f / 163f))

            GlyphDevicePreview(
                enabled = illuminated,
                brightness = brightness,
                previewHeight = phoneHeight,
                levels = levels,
                levelsProvider = levelsProvider,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 32.dp)
                    .wrapContentSize(
                        align = Alignment.TopCenter,
                        unbounded = true
                    )
            )

            FilledIconButton(
                onClick = onPreview,
                enabled = previewEnabled,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .size(48.dp)
                    .semantics {
                        contentDescription = if (playing) "Stop preview" else "Play preview"
                    }
            ) {
                // Draw a simple play/stop icon without another dependency.
                val iconColor = LocalContentColor.current
                Canvas(Modifier.size(24.dp)) {
                    val w = size.width
                    val h = size.height
                    val path = Path().apply {
                        if (playing) {
                            moveTo(w * 0.27f, h * 0.27f)
                            lineTo(w * 0.73f, h * 0.27f)
                            lineTo(w * 0.73f, h * 0.73f)
                            lineTo(w * 0.27f, h * 0.73f)
                        } else {
                            moveTo(w * 0.30f, h * 0.18f)
                            lineTo(w * 0.78f, h * 0.50f)
                            lineTo(w * 0.30f, h * 0.82f)
                        }
                        close()
                    }
                    drawPath(
                        path = path,
                        color = iconColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }
    }
}
