package dev.sam.asteroidsparts.features.glyph.charging

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.glyphGeneratedPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.indicatorPreviewLevels
import kotlin.math.roundToInt
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference

/** Foreground LED preview; background charging detection is not connected yet. */
@Composable
fun ChargingScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    onBack: () -> Unit
) {
    var batteryLevel by rememberGlyphState("ChargingScreen/batteryLevel") { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var strip by rememberChargingStrip()
    val animation = remember(strip) { GlyphGeneratedPatterns.progress(strip) }
    val frame = glyphGeneratedPreviewFrame(playing, glyphEnabled, brightness, animation) { playing = false }
    val demoLevel = frame?.let { (strip.fraction(it) * 100).roundToInt() }
    val idleFrame = GlyphGeneratedPatterns.level(strip, if (glyphEnabled && batteryLevel) 0.6f else 0f)
    val colors = MaterialTheme.colorScheme

    SettingsPage(title = "Charging", onBack = onBack) { padding ->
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
                illuminated = glyphEnabled && (playing || batteryLevel),
                brightness = brightness,
                playing = playing,
                previewEnabled = glyphEnabled,
                onPreview = { playing = !playing },
                levels = (frame ?: idleFrame).indicatorPreviewLevels(brightness)
            )

            if (demoLevel != null) {
                Text("$demoLevel% · Charging preview", style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
            }

            SettingsGroup(title = "Charging") {
                SwitchPreference(
                    title = "Battery level",
                    summary = "Show battery level when plugging in",
                    checked = batteryLevel,
                    enabled = glyphEnabled,
                    index = 0, count = 2,
                    onCheckedChange = { batteryLevel = it }
                )
                ChargingStripPreference(strip, glyphEnabled) { selected ->
                    strip = selected
                    playing = true
                }
            }

            Text(
                if (glyphEnabled) {
                    "Preview fills only the selected strip. Automatic charging detection will be connected later."
                } else {
                    "Turn on Glyph lights to use the battery level indicator."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }
    }
}
