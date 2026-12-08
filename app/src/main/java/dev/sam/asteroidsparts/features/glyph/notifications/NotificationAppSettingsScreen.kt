package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.engine.glyphCardPreviewLevels
import dev.sam.asteroidsparts.features.glyph.calls.InstalledAppIcon
import dev.sam.asteroidsparts.features.glyph.data.AppNotificationRule
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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

/** Persistent application-wide override. Real channel discovery is a separate milestone. */
@Composable
internal fun NotificationAppSettingsScreen(
    app: String, packageName: String, glyphEnabled: Boolean, brightness: Float,
    rule: AppNotificationRule, globalPattern: String, globalReverse: Boolean,
    bundledPatterns: List<String>,
    onRuleChange: ((AppNotificationRule) -> AppNotificationRule) -> Unit,
    onBack: () -> Unit,
) {
    val navigation = LocalGlyphNavigation.current
    val colors = MaterialTheme.colorScheme
    val pattern = rule.pattern ?: globalPattern
    val reverse = if (rule.pattern == null) globalReverse else rule.reverse
    if (navigation.index("notification-editor", -1) == -2) {
        NotificationPatternEditor(title = "Notification animation", subtitle = "$app · All channels",
            glyphEnabled = glyphEnabled && rule.enabled, brightness = brightness, pattern = pattern,
            reversed = reverse, bundledPatterns = bundledPatterns,
            onPatternChange = { value -> onRuleChange { it.copy(pattern = value, reverse = reverse) } },
            onReverseChange = { value -> onRuleChange { it.copy(pattern = it.pattern ?: globalPattern, reverse = value) } },
            onBack = { navigation.close() })
        return
    }
    SettingsPage(title = app, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                InstalledAppIcon(packageName, app)
            }
            NotificationEditorMasterSwitch("Enable notification animation", glyphEnabled, rule.enabled) { value ->
                onRuleChange { it.copy(enabled = value) }
            }
            if (rule.enabled) {
                SettingsGroup(title = "Animation") {
                    SwitchPreference(title = "Use global animation", summary = "Inherit the main notification settings",
                        checked = rule.pattern == null, enabled = glyphEnabled,
                        onCheckedChange = { inherit -> onRuleChange {
                            if (inherit) it.copy(pattern = null, reverse = false)
                            else it.copy(pattern = globalPattern, reverse = globalReverse)
                        } }, index = 0, count = 2)
                    NotificationSettingRow(title = "Pattern", summary = pattern + if (reverse) " · Reversed" else "",
                        enabled = glyphEnabled && rule.pattern != null, index = 1, count = 2,
                        onClick = { navigation.open("notification-editor", -2) })
                }
                Text("Notification channels will be available after real channel discovery is connected.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

/** Shared visual editor for an application-wide pattern or a specific channel. */
@Composable
private fun NotificationPatternEditor(
    title: String,
    subtitle: String,
    glyphEnabled: Boolean,
    brightness: Float,
    pattern: String,
    reversed: Boolean,
    bundledPatterns: List<String>,
    onPatternChange: (String) -> Unit,
    onReverseChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    channelEnabled: Boolean? = null,
    onChannelEnabledChange: ((Boolean) -> Unit)? = null,
    canDelete: Boolean = false,
    onDelete: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val navigation = LocalGlyphNavigation.current
    val showPatterns = navigation.has("notification-editor-pattern")
    var confirmDelete by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    if (showPatterns) {
        GlyphAnimationPickerScreen(title = "Pattern", glyphEnabled = glyphEnabled,
            brightness = brightness, selectedPattern = pattern, bundledPatterns = bundledPatterns,
            assetCategory = "notification",
            reversePreview = reversed,
            onApply = { onPatternChange(it); navigation.close() },
            onBack = { navigation.close() })
        return
    }
    val previewLevels = glyphCardPreviewLevels(
        playing, glyphEnabled, brightness, category = "notification", pattern = pattern, reverse = reversed,
        onFinished = { playing = false }
    )

    SettingsPage(title = title, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(subtitle, style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
            GlyphOptionPreviewCard(illuminated = glyphEnabled && (playing || channelEnabled != false),
                levels = previewLevels,
                brightness = brightness, playing = playing, previewEnabled = glyphEnabled,
                onPreview = { playing = !playing })
            if (channelEnabled != null && onChannelEnabledChange != null) {
                NotificationEditorMasterSwitch("Enable notification animation", glyphEnabled,
                    channelEnabled, onChannelEnabledChange)
            }
            SettingsGroup(title = "Animation") {
                NotificationSettingRow(title = "Pattern", summary = pattern,
                    enabled = glyphEnabled, index = 0, count = 3, onClick = {
                        playing = false
                        navigation.open("notification-editor-pattern")
                    })
                NotificationSettingRow(title = "Live Preview", summary = "Play the selected Glyph pattern · Sound not connected",
                    enabled = glyphEnabled, index = 1, count = 3, onClick = { playing = !playing })
                SwitchPreference(title = "Reverse animation", summary = "Play animation from end to beginning",
                    checked = reversed, enabled = glyphEnabled, onCheckedChange = onReverseChange,
                    index = 2, count = 3)
            }
            if (onDelete != null) {
                SettingsGroup(title = "Manage settings") {
                    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(0, 1),
                        color = colors.settingsPreferenceBackground) {
                        Row(Modifier.fillMaxWidth().clickable(enabled = canDelete, role = Role.Button,
                            onClick = { confirmDelete = true }).heightIn(min = 72.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Delete settings", style = MaterialTheme.typography.titleMedium,
                                    color = colors.error.copy(alpha = if (canDelete) 1f else .38f))
                                Text("Restore default channel configuration", style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant.copy(alpha = if (canDelete) 1f else .38f))
                            }
                            if (canDelete) SettingsArrow()
                        }
                    }
                }
            }
            Text("The selected animation applies to new notifications from this app. Sound synchronization is not connected yet.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
    if (confirmDelete && onDelete != null) {
        AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground, onDismissRequest = { confirmDelete = false },
            title = { Text("Delete settings?") },
            text = { Text("Restore the default animation settings for this notification channel?") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) {
                Text("Delete", color = colors.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    }
}

@Composable
private fun NotificationEditorMasterSwitch(title: String, enabled: Boolean, checked: Boolean,
    onCheckedChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp),
        color = if (checked && enabled) colors.settingsMasterOn else colors.settingsMasterOff,
        contentColor = if (checked && enabled) colors.settingsMasterOnContent else colors.settingsMasterOffContent) {
        Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled,
            role = Role.Switch, onValueChange = onCheckedChange).heightIn(min = 68.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = null, enabled = enabled,
                thumbContent = { Text(if (checked) "✓" else "×", style = MaterialTheme.typography.labelLarge) })
        }
    }
}

@Composable
private fun NotificationConfigSplitRow(title: String, summary: String, checked: Boolean,
    enabled: Boolean, onCheckedChange: (Boolean) -> Unit, onClick: () -> Unit,
    index: Int = 0, count: Int = 1) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else .38f
    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, count), color = colors.settingsPreferenceBackground) {
        Row(Modifier.fillMaxWidth().heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface.copy(alpha = alpha))
                    Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant.copy(alpha = alpha))
                }
                if (enabled) SettingsArrow()
            }
            VerticalDivider(Modifier.height(36.dp), color = colors.outlineVariant)
            Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = "Enable $title" },
                    thumbContent = { Text(if (checked) "✓" else "×", style = MaterialTheme.typography.labelLarge) })
            }
        }
    }
}
