package dev.sam.asteroidsparts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun FlipToGlyphScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    var playing by remember { mutableStateOf(false) }
    var pulseOn by remember { mutableStateOf(false) }

    // Temporary visual-only pulse. Replace this with the actual Clover
    // flip animation after verifying its CSV format and playback logic.
    LaunchedEffect(playing, glyphEnabled) {
        if (!playing || !glyphEnabled) {
            pulseOn = false
            playing = false
            return@LaunchedEffect
        }
        repeat(2) {
            pulseOn = true
            delay(450)
            pulseOn = false
            delay(350)
        }
        playing = false
    }

    BackHandler(onBack = onBack)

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
            GlyphOptionPreviewCard(
                illuminated = glyphEnabled &&
                        (if (playing) pulseOn else enabled),
                brightness = brightness,
                playing = playing,
                previewEnabled = glyphEnabled,
                onPreview = { playing = !playing }
            )

            SettingsGroup {
                SwitchPreference(
                    title = "Flip to Glyph",
                    summary = "Enable face-down Glyph behavior",
                    checked = enabled,
                    enabled = glyphEnabled,
                    onCheckedChange = onEnabledChange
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
                text = "Preview the Glyph lights using the play button. This preview does not control the phone hardware.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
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
    onPreview: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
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