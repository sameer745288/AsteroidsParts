package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.engine.glyphCardPreviewLevels
import dev.sam.asteroidsparts.features.glyph.calls.InstalledAppIcon
import dev.sam.asteroidsparts.features.glyph.data.AppNotificationRule
import dev.sam.asteroidsparts.features.glyph.data.ChannelNotificationRule
import androidx.compose.foundation.lazy.LazyColumn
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

/** Persistent app-wide settings and channel-specific overrides. */
@Composable
internal fun NotificationAppSettingsScreen(
    app: String, packageName: String, glyphEnabled: Boolean, brightness: Float,
    rule: AppNotificationRule, globalPattern: String, globalReverse: Boolean,
    bundledPatterns: List<String>,
    observedChannels: Map<String, String>,
    onRuleChange: ((AppNotificationRule) -> AppNotificationRule) -> Unit,
    onBack: () -> Unit,
) {
    val navigation = LocalGlyphNavigation.current
    val colors = MaterialTheme.colorScheme
    val pattern = rule.pattern ?: globalPattern
    val reverse = if (rule.pattern == null) globalReverse else rule.reverse
    val channels = remember(observedChannels, rule.channels) {
        (rule.channels.keys.associateWith { it } + observedChannels).entries
            .sortedWith(compareBy({ it.value.lowercase() }, { it.key }))
    }
    val channelId = navigation.value("notification-channel")?.removePrefix("channel:")
    if (channelId != null) {
        val channel = rule.channels[channelId] ?: ChannelNotificationRule()
        val channelPattern = channel.pattern ?: pattern
        val channelReverse = if (channel.pattern == null) reverse else channel.reverse
        fun update(change: (ChannelNotificationRule) -> ChannelNotificationRule) {
            onRuleChange { old ->
                val next = change(old.channels[channelId] ?: ChannelNotificationRule())
                old.copy(channels = if (next == ChannelNotificationRule()) old.channels - channelId
                    else old.channels + (channelId to next))
            }
        }
        NotificationPatternEditor(title = observedChannels[channelId] ?: channelId,
            subtitle = "$app · Notification channel", glyphEnabled = glyphEnabled && rule.enabled,
            brightness = brightness, pattern = channelPattern, reversed = channelReverse,
            bundledPatterns = bundledPatterns,
            onPatternChange = { value -> update { it.copy(pattern = value, reverse = channelReverse) } },
            onReverseChange = { value -> update { it.copy(pattern = it.pattern ?: pattern, reverse = value) } },
            onBack = { navigation.close() }, channelEnabled = channel.enabled,
            onChannelEnabledChange = { value -> update { it.copy(enabled = value) } },
            inherited = channel.pattern == null,
            onInheritChange = { inherit -> update {
                if (inherit) it.copy(pattern = null, reverse = false)
                else it.copy(pattern = pattern, reverse = reverse)
            } },
            canDelete = channelId in rule.channels,
            onDelete = { onRuleChange { it.copy(channels = it.channels - channelId) }; navigation.close() })
        return
    }
    if (navigation.has("notification-channels")) {
        SettingsPage(title = "Notification channels", onBack = { navigation.close() }) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                item(key = "header") {
                    Text("$app · Channels observed by the Glyph listener. Receive a notification to discover more.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp))
                }
                if (channels.isEmpty()) item(key = "empty") {
                    Text("No channels discovered yet. Allow notification access and receive a notification from this app.",
                        modifier = Modifier.padding(16.dp), color = colors.onSurfaceVariant)
                }
                items(channels.size, key = { "channel:${channels[it].key}" }) { index ->
                    val (id, name) = channels[index]
                    val channel = rule.channels[id]
                    val description = when {
                        channel?.enabled == false -> "Off"
                        channel?.pattern != null -> channel.pattern + if (channel.reverse) " · Reversed" else ""
                        else -> "Use app animation"
                    }
                    NotificationSettingRow(title = name, summary = description, enabled = glyphEnabled && rule.enabled,
                        index = index, count = channels.size,
                        onClick = { navigation.open("notification-channel", "channel:$id") })
                }
            }
        }
        return
    }
    if (navigation.index("notification-editor", -1) == -2) {
        NotificationPatternEditor(title = "Notification animation", subtitle = "$app · Default for all channels",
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
                SettingsGroup(title = "Channels") {
                    NotificationSettingRow(title = "Notification channels",
                        summary = if (channels.isEmpty()) "Receive notifications to discover channels" else "${channels.size} discovered or configured",
                        enabled = glyphEnabled, onClick = { navigation.open("notification-channels") })
                }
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
    inherited: Boolean? = null,
    onInheritChange: ((Boolean) -> Unit)? = null,
    canDelete: Boolean = false,
    onDelete: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val navigation = LocalGlyphNavigation.current
    val showPatterns = navigation.has("notification-editor-pattern")
    val playbackEnabled = glyphEnabled && channelEnabled != false
    val custom = inherited != true
    var confirmDelete by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    if (showPatterns) {
        GlyphAnimationPickerScreen(title = "Pattern", glyphEnabled = playbackEnabled,
            brightness = brightness, selectedPattern = pattern, bundledPatterns = bundledPatterns,
            assetCategory = "notification",
            reversePreview = reversed,
            onApply = { onPatternChange(it); navigation.close() },
            onBack = { navigation.close() })
        return
    }
    val previewLevels = glyphCardPreviewLevels(
        playing, playbackEnabled, brightness, category = "notification", pattern = pattern, reverse = reversed,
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
                brightness = brightness, playing = playing, previewEnabled = playbackEnabled,
                onPreview = { playing = !playing })
            if (channelEnabled != null && onChannelEnabledChange != null) {
                NotificationEditorMasterSwitch("Enable notification animation", glyphEnabled,
                    channelEnabled) { value -> playing = false; onChannelEnabledChange(value) }
            }
            val offset = if (inherited != null && onInheritChange != null) 1 else 0
            SettingsGroup(title = "Animation") {
                if (inherited != null && onInheritChange != null) {
                    SwitchPreference(title = "Use app animation", summary = "Inherit this app’s effective pattern",
                        checked = inherited, enabled = playbackEnabled, onCheckedChange = onInheritChange,
                        index = 0, count = 4)
                }
                NotificationSettingRow(title = "Pattern", summary = pattern,
                    enabled = playbackEnabled && custom, index = offset, count = 3 + offset, onClick = {
                        playing = false
                        navigation.open("notification-editor-pattern")
                    })
                NotificationSettingRow(title = "Live Preview", summary = "Play the selected Glyph pattern · Sound not connected",
                    enabled = playbackEnabled, index = 1 + offset, count = 3 + offset, onClick = { playing = !playing })
                SwitchPreference(title = "Reverse animation", summary = "Play animation from end to beginning",
                    checked = reversed, enabled = playbackEnabled && custom, onCheckedChange = onReverseChange,
                    index = 2 + offset, count = 3 + offset)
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
            Text(if (channelEnabled != null) "These settings apply only to this notification channel. Sound synchronization is not connected yet."
                else "The selected animation applies to new notifications from this app unless a channel overrides it. Sound synchronization is not connected yet.",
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
