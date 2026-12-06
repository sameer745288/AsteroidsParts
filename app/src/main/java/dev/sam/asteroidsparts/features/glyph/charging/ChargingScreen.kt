package dev.sam.asteroidsparts.features.glyph.charging

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference

/** UI-only Charging settings. No hardware or Android system settings are written. */
@Composable
fun ChargingScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    onBack: () -> Unit
) {
    var batteryLevel by rememberGlyphState("ChargingScreen/batteryLevel") { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var demoLevel by remember { mutableIntStateOf(60) }
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(playing, glyphEnabled) {
        if (!playing || !glyphEnabled) {
            playing = false
            return@LaunchedEffect
        }
        // Visual-only demonstration of a charging-level display.
        for (step in 0..10) {
            demoLevel = step * 10
            delay(200)
        }
        playing = false
    }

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
                illuminated = glyphEnabled &&
                    (if (playing) demoLevel > 0 else batteryLevel),
                brightness = brightness,
                playing = playing,
                previewEnabled = glyphEnabled,
                onPreview = { playing = !playing }
            )

            SettingsGroup(title = "Charging") {
                SwitchPreference(
                    title = "Battery level",
                    summary = "Show battery level when plugging in",
                    checked = batteryLevel,
                    enabled = glyphEnabled,
                    onCheckedChange = { batteryLevel = it }
                )
            }

            Text(
                if (glyphEnabled) {
                    "The battery level animation is only a preview. Real charging detection will be connected later."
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
