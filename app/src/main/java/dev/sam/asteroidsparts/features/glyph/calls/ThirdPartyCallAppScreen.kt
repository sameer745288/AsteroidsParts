package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.engine.glyphCardPreviewLevels
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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


@Composable
internal fun ThirdPartyCallAppRow(
    app: String, packageName: String, checked: Boolean, pattern: String, reversed: Boolean,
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
                InstalledAppIcon(packageName, app)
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

/** Render the installed application's own icon, without Monet tint or a forced circular mask. */
@Composable
private fun InstalledAppIcon(packageName: String, app: String) {
    val context = LocalContext.current.applicationContext
    val sizePx = with(LocalDensity.current) { 40.dp.roundToPx().coerceAtLeast(1) }
    key(context, packageName, sizePx) {
        val bitmap by produceState<ImageBitmap?>(initialValue = null) {
            value = withContext(Dispatchers.IO) {
                try {
                    context.packageManager.getApplicationIcon(packageName)
                        .toBitmap(width = sizePx, height = sizePx)
                        .asImageBitmap()
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                } catch (_: RuntimeException) {
                    null
                }
            }
        }
        val icon = bitmap
        if (icon != null) {
            Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(40.dp))
        } else {
            AppInitialIcon(app)
        }
    }
}

@Composable
private fun AppInitialIcon(app: String) {
    Surface(Modifier.size(40.dp), shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            Text(app.take(1), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** App-specific configuration. CallAnimationScreen persists app rules by package name. */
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

    if (showPatterns) {
        GlyphAnimationPickerScreen(title = "Pattern", glyphEnabled = glyphEnabled,
            brightness = brightness, selectedPattern = pattern, bundledPatterns = bundledPatterns,
            assetCategory = "call",
            reversePreview = reversed,
            onApply = { onPatternChange(it); navigation.close() },
            onBack = { navigation.close() })
        return
    }
    val previewLevels = glyphCardPreviewLevels(
        playing, glyphEnabled, brightness, category = "call", pattern = pattern, reverse = reversed,
        onFinished = { playing = false }
    )

    SettingsPage(title = app, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            GlyphOptionPreviewCard(
                illuminated = glyphEnabled && (playing || enabled),
                levels = previewLevels,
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
                    navigation.open("call-app-pattern")
                }
                AppCallPreference("Live Preview", "Play the selected Glyph pattern · Sound not connected",
                    glyphEnabled, 1, 3) { playing = !playing }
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
                            Text("Remove this app’s custom rule and disable call animations", style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant.copy(alpha = if (configured) 1f else .38f))
                        }
                        if (configured) SettingsArrow()
                    }
                }
            }
            Text("Incoming call notifications from this app can trigger the selected pattern when notification access is enabled.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
    if (confirmDelete) {
        AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground, onDismissRequest = { confirmDelete = false },
            title = { Text("Delete settings?") },
            text = { Text("Remove the custom call animation settings and disable Glyph calls for $app?") },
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
