package dev.sam.asteroidsparts.features.glyph.calls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsMasterOff
import dev.sam.asteroidsparts.ui.theme.settingsMasterOffContent
import dev.sam.asteroidsparts.ui.theme.settingsMasterOn
import dev.sam.asteroidsparts.ui.theme.settingsMasterOnContent
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.features.glyph.animations.GlyphAnimationPickerScreen
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

// Illustrative entries only. These do not represent discovered installed apps.
internal val demoCallingApps = listOf("Signal", "Telegram", "WhatsApp")

@Composable
internal fun ThirdPartyCallAppRow(
    app: String, checked: Boolean, pattern: String, reversed: Boolean,
    glyphEnabled: Boolean, index: Int, count: Int,
    onCheckedChange: (Boolean) -> Unit, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (glyphEnabled) 1f else .38f
    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, count),
        color = colors.settingsPreferenceBackground) {
        Row(Modifier.fillMaxWidth().heightIn(min = 76.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(enabled = glyphEnabled,
                role = Role.Button, onClick = onClick).heightIn(min = 76.dp)
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DemoAppIcon(app)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(app, style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface.copy(alpha = alpha))
                    Text(if (checked) pattern + if (reversed) " · Reversed" else "" else "Off",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant.copy(alpha = alpha))
                }
                SettingsArrow()
            }
            VerticalDivider(Modifier.height(36.dp), color = colors.outlineVariant)
            Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Switch(checked = checked, onCheckedChange = onCheckedChange,
                    enabled = glyphEnabled,
                    modifier = Modifier.semantics { contentDescription = "Enable $app call animation" },
                    thumbContent = { Text(if (checked) "✓" else "×",
                        style = MaterialTheme.typography.labelLarge) })
            }
        }
    }
}

@Composable
private fun DemoAppIcon(app: String) {
    Surface(Modifier.size(40.dp), shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            Text(app.take(1), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** App-specific configuration. CallAnimationScreen owns all prototype settings. */
@Composable
internal fun ThirdPartyCallAppScreen(
    app: String, glyphEnabled: Boolean, brightness: Float,
    enabled: Boolean, pattern: String, reversed: Boolean, configured: Boolean,
    bundledPatterns: List<String>, onEnabledChange: (Boolean) -> Unit,
    onPatternChange: (String) -> Unit, onReverseChange: (Boolean) -> Unit,
    onDelete: () -> Unit, onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val navigation = LocalGlyphNavigation.current
    val showPatterns = navigation.has("call-app-pattern")
    var confirmDelete by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var pulseOn by remember { mutableStateOf(false) }

    if (showPatterns) {
        GlyphAnimationPickerScreen(title = "Pattern", glyphEnabled = glyphEnabled,
            brightness = brightness, selectedPattern = pattern, bundledPatterns = bundledPatterns,
            assetCategory = "call",
            reversePreview = reversed,
            onApply = { onPatternChange(it); navigation.close() },
            onBack = { navigation.close() })
        return
    }
    LaunchedEffect(playing, glyphEnabled) {
        if (!playing || !glyphEnabled) {
            pulseOn = false
            playing = false
            return@LaunchedEffect
        }
        repeat(3) {
            pulseOn = true
            delay(280)
            pulseOn = false
            delay(220)
        }
        playing = false
    }

    SettingsPage(title = app, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            GlyphOptionPreviewCard(
                illuminated = glyphEnabled && (if (playing) pulseOn else enabled),
                brightness = brightness, playing = playing,
                previewEnabled = glyphEnabled, onPreview = { playing = !playing })
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp),
                color = if (enabled && glyphEnabled) colors.settingsMasterOn else colors.settingsMasterOff,
                contentColor = if (enabled && glyphEnabled) colors.settingsMasterOnContent else colors.settingsMasterOffContent) {
                Row(Modifier.fillMaxWidth().toggleable(value = enabled, enabled = glyphEnabled,
                    role = Role.Switch, onValueChange = onEnabledChange).heightIn(min = 68.dp)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Enable call animation", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = null, enabled = glyphEnabled,
                        thumbContent = { Text(if (enabled) "✓" else "×",
                            style = MaterialTheme.typography.labelLarge) })
                }
            }
            SettingsGroup(title = "Animation") {
                AppCallPreference("Pattern", pattern, glyphEnabled, 0, 3) {
                    playing = false
                    pulseOn = false
                    navigation.open("call-app-pattern")
                }
                AppCallPreference("Live Preview", "Physical Glyphs and sound · Not connected yet",
                    false, 1, 3) {}
                SwitchPreference(title = "Reverse animation",
                    summary = "Play animation from end to beginning", checked = reversed,
                    enabled = glyphEnabled, onCheckedChange = onReverseChange, index = 2, count = 3)
            }
            SettingsGroup(title = "Manage settings") {
                Surface(Modifier.fillMaxWidth(), shape = preferenceShape(0, 1),
                    color = colors.settingsPreferenceBackground) {
                    Row(Modifier.fillMaxWidth().clickable(enabled = configured,
                        role = Role.Button, onClick = { confirmDelete = true })
                        .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Delete settings", style = MaterialTheme.typography.titleMedium,
                                color = colors.error.copy(alpha = if (configured) 1f else .38f))
                            Text("Restore default app configuration", style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant.copy(alpha = if (configured) 1f else .38f))
                        }
                        if (configured) SettingsArrow()
                    }
                }
            }
            Text("Sample app · UI prototype. Actual calling app discovery, playback and hardware control are not connected.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
    if (confirmDelete) {
        AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground, onDismissRequest = { confirmDelete = false },
            title = { Text("Delete settings?") },
            text = { Text("Restore the default call animation settings for $app?") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) {
                Text("Delete", color = colors.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    }
}

@Composable
private fun AppCallPreference(title: String, summary: String, enabled: Boolean,
    index: Int, count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else .38f
    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, count),
        color = colors.settingsPreferenceBackground) {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface.copy(alpha = alpha))
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant.copy(alpha = alpha))
            }
            if (enabled) SettingsArrow()
        }
    }
}
