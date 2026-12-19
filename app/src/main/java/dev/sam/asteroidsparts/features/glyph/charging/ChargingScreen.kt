package dev.sam.asteroidsparts.features.glyph.charging

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.glyphGeneratedPreviewFrame
import dev.sam.asteroidsparts.features.glyph.engine.OnGlyphPreviewPause
import dev.sam.asteroidsparts.features.glyph.engine.indicatorPreviewLevels
import kotlin.math.roundToInt
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference

/** Charging preferences and foreground preview; the event monitor is hosted separately. */
@Composable
internal fun ChargingScreen(
    settings: GlyphSettings,
    repository: GlyphSettingsRepository,
    onBack: () -> Unit
) {
    val glyphEnabled = settings.enabled
    val brightness = settings.brightness
    val batteryLevel = settings.chargingEnabled
    var playing by remember { mutableStateOf(false) }
    val strip = settings.chargingStrip
    val direction = settings.chargingDirection
    var requestedDirection by remember { mutableStateOf<GlyphFillDirection?>(null) }
    var requestedStrip by remember { mutableStateOf<GlyphStrip?>(null) }
    // Wait for the committed selection before starting physical playback.
    LaunchedEffect(strip, requestedStrip) {
        if (requestedStrip == strip) {
            requestedStrip = null
            playing = true
        }
    }
    LaunchedEffect(direction, requestedDirection) {
        if (requestedDirection == direction) {
            requestedDirection = null
            playing = true
        }
    }
    OnGlyphPreviewPause {
        requestedStrip = null
        requestedDirection = null
        playing = false
    }
    val animation = remember(strip, direction) { GlyphGeneratedPatterns.progress(strip, direction) }
    val frame = glyphGeneratedPreviewFrame(playing, glyphEnabled, brightness, animation) { playing = false }
    val demoLevel = frame?.let { (strip.fraction(it) * 100).roundToInt() }
    val idleFrame = GlyphGeneratedPatterns.indicatorLevel(strip, if (glyphEnabled && batteryLevel) 0.6f else 0f, direction)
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
                Text("$demoLevel% · Simulated LED fill", style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
            }

            SettingsGroup(title = "Charging") {
                SwitchPreference(
                    title = "Battery level",
                    summary = "Show battery level when plugging in",
                    checked = batteryLevel,
                    enabled = glyphEnabled,
                    index = 0, count = 4,
                    onCheckedChange = { value -> repository.submit { it.copy(chargingEnabled = value) } }
                )
                ChargingStripPreference(strip, glyphEnabled) { selected ->
                    playing = false
                    requestedDirection = null
                    requestedStrip = selected
                    repository.submit { it.copy(chargingStrip = selected) }
                }
                GlyphDirectionPreference(direction, glyphEnabled, index = 2, count = 4) { selected ->
                    playing = false
                    requestedStrip = null
                    requestedDirection = selected
                    repository.submit { it.copy(chargingDirection = selected) }
                }
                ChargingShakePreference(settings, repository)
            }

            Text(
                if (glyphEnabled) {
                    "Preview fills only the selected strip. Automatic playback uses the actual battery level when the charging monitor is active."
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
