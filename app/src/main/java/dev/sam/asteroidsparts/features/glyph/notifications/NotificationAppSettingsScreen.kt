package dev.sam.asteroidsparts.features.glyph.notifications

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
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

// Fictional channel labels for the UI prototype, not installed app data.
private data class DemoChannelGroup(val title: String, val channels: List<String>)

private fun sampleChannelGroups(app: String): List<DemoChannelGroup> = when (app) {
    "Gmail" -> listOf(
        DemoChannelGroup("Mail", listOf("Incoming mail", "Important mail")),
        DemoChannelGroup("Other", listOf("Account alerts", "Sync status")))
    "Messages" -> listOf(
        DemoChannelGroup("Messages", listOf("Incoming messages", "Group messages")),
        DemoChannelGroup("Other", listOf("Service notifications", "Background activity")))
    else -> listOf(
        DemoChannelGroup("Messages", listOf("Private messages", "Group messages")),
        DemoChannelGroup("Other", listOf("Calls", "Other notifications")))
}

/** UI-only app configuration. The parent retains app enablement and holds saveable state. */
@Composable
internal fun NotificationAppSettingsScreen(
    app: String,
    glyphEnabled: Boolean,
    brightness: Float,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    bundledPatterns: List<String>,
    onSummaryChange: (String) -> Unit,
    onBack: () -> Unit
) {
    val groups = remember(app) { sampleChannelGroups(app) }
    val channels = remember(groups) { groups.flatMap { it.channels } }
    var useGlobal by rememberGlyphState("NotificationAppSettingsScreen/$app/useGlobal") { mutableStateOf(true) }
    var appPattern by rememberGlyphState("NotificationAppSettingsScreen/$app/appPattern") { mutableStateOf("Sharp") }
    var appReversed by rememberGlyphState("NotificationAppSettingsScreen/$app/appReversed") { mutableStateOf(false) }
    var channelEnabled by rememberGlyphState("NotificationAppSettingsScreen/$app/channelEnabled") {
        mutableStateOf(ArrayList(List(channels.size) { true }))
    }
    // Empty pattern means inherit the app's pattern. Explicit settings are tracked separately.
    var channelPatterns by rememberGlyphState("NotificationAppSettingsScreen/$app/channelPatterns") {
        mutableStateOf(ArrayList(List(channels.size) { "" }))
    }
    var channelReversed by rememberGlyphState("NotificationAppSettingsScreen/$app/channelReversed") {
        mutableStateOf(ArrayList(List(channels.size) { false }))
    }
    var channelConfigured by rememberGlyphState("NotificationAppSettingsScreen/$app/channelConfigured") {
        mutableStateOf(ArrayList(List(channels.size) { false }))
    }
    var expandedGroups by rememberGlyphState("NotificationAppSettingsScreen/$app/expandedGroups") {
        mutableStateOf(ArrayList(List(groups.size) { true }))
    }
    // -1: channel overview, -2: app-wide editor, >= 0: channel editor.
    val navigation = LocalGlyphNavigation.current
    val editor = navigation.index("notification-editor", -1)
    val scroll = rememberScrollState()
    val colors = MaterialTheme.colorScheme

    fun updateChannelEnabled(index: Int, value: Boolean) {
        channelEnabled = ArrayList(channelEnabled).apply { set(index, value) }
        channelConfigured = ArrayList(channelConfigured).apply { set(index, true) }
    }
    fun channelPattern(index: Int): String = channelPatterns[index].ifEmpty { appPattern }
    fun resetChannel(index: Int) {
        channelEnabled = ArrayList(channelEnabled).apply { set(index, true) }
        channelPatterns = ArrayList(channelPatterns).apply { set(index, "") }
        channelReversed = ArrayList(channelReversed).apply { set(index, false) }
        channelConfigured = ArrayList(channelConfigured).apply { set(index, false) }
    }
    val configuredCount = channelConfigured.count { it }
    val appSummary = if (useGlobal) {
        appPattern + if (appReversed) " · Reversed" else ""
    } else {
        "$configuredCount " + if (configuredCount == 1) "channel configured" else "channels configured"
    }
    val latestSummaryCallback by rememberUpdatedState(onSummaryChange)
    LaunchedEffect(appSummary) { latestSummaryCallback(appSummary) }

    if (editor == -2) {
        NotificationPatternEditor(
            title = "Notification animation",
            subtitle = "$app · All channels",
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            pattern = appPattern,
            reversed = appReversed,
            bundledPatterns = bundledPatterns,
            onPatternChange = { appPattern = it },
            onReverseChange = { appReversed = it },
            onBack = { navigation.close() }
        )
        return
    }
    if (editor in channels.indices) {
        val index = editor
        NotificationPatternEditor(
            title = "Notification animation",
            subtitle = "$app · ${channels[index]}",
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            pattern = channelPattern(index),
            reversed = channelReversed[index],
            bundledPatterns = bundledPatterns,
            onPatternChange = { value ->
                channelPatterns = ArrayList(channelPatterns).apply { set(index, value) }
                channelConfigured = ArrayList(channelConfigured).apply { set(index, true) }
            },
            onReverseChange = { value ->
                channelReversed = ArrayList(channelReversed).apply { set(index, value) }
                channelConfigured = ArrayList(channelConfigured).apply { set(index, true) }
            },
            channelEnabled = channelEnabled[index],
            onChannelEnabledChange = { updateChannelEnabled(index, it) },
            canDelete = channelConfigured[index],
            onDelete = { resetChannel(index); navigation.close() },
            onBack = { navigation.close() }
        )
        return
    }

    SettingsPage(title = app, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll)
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Surface(Modifier.size(64.dp), shape = CircleShape,
                    color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(app.take(1), style = MaterialTheme.typography.headlineMedium)
                    }
                }
            }
            NotificationEditorMasterSwitch(
                title = "Enable notification animation", enabled = glyphEnabled,
                checked = enabled, onCheckedChange = onEnabledChange
            )
            if (enabled) {
                SettingsGroup {
                    NotificationConfigSplitRow(
                        title = "Use global animation",
                        summary = "Use the selected animation for all notification channels ($appPattern${if (appReversed) " · Reversed" else ""})",
                        checked = useGlobal, enabled = glyphEnabled,
                        onCheckedChange = { useGlobal = it },
                        onClick = { navigation.open("notification-editor", -2) }
                    )
                }
                Text(if (useGlobal) "Turn off global animation to customize individual channels."
                    else "Customize each notification channel independently.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp))
                Text("Notification channels", style = MaterialTheme.typography.titleSmall,
                    color = colors.primary, modifier = Modifier.padding(horizontal = 16.dp))
                groups.forEachIndexed { groupIndex, group ->
                    val expanded = expandedGroups[groupIndex]
                    val start = groups.take(groupIndex).sumOf { it.channels.size }
                    val count = if (expanded) group.channels.size + 1 else 1
                    SettingsGroup {
                        Surface(Modifier.fillMaxWidth(), shape = preferenceShape(0, count),
                            color = colors.settingsPreferenceBackground) {
                            Row(Modifier.fillMaxWidth().clickable(role = Role.Button,
                                onClickLabel = if (expanded) "Collapse ${group.title}" else "Expand ${group.title}") {
                                expandedGroups = ArrayList(expandedGroups).apply { set(groupIndex, !expanded) }
                            }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(group.title, style = MaterialTheme.typography.titleMedium)
                                    Text("${group.channels.size} channels", style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant)
                                }
                                Text(if (expanded) "⌃" else "⌄", style = MaterialTheme.typography.titleLarge,
                                    color = colors.onSurfaceVariant)
                            }
                        }
                        if (expanded) {
                            group.channels.forEachIndexed { offset, name ->
                                val index = start + offset
                                val summary = when {
                                    useGlobal -> "Global animation"
                                    !channelEnabled[index] -> "Off"
                                    !channelConfigured[index] -> "Default · ${channelPattern(index)}"
                                    else -> channelPattern(index) + if (channelReversed[index]) " · Reversed" else ""
                                }
                                NotificationConfigSplitRow(title = name, summary = summary,
                                    checked = channelEnabled[index], enabled = glyphEnabled && !useGlobal,
                                    index = offset + 1, count = count,
                                    onCheckedChange = { updateChannelEnabled(index, it) },
                                    onClick = { navigation.open("notification-editor", index) })
                            }
                        }
                    }
                }
            }
            Text(if (!enabled) "Enable notification animation for this app to configure its channels."
                else "$configuredCount ${if (configuredCount == 1) "channel" else "channels"} configured · Sample notification data for UI testing.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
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
    var pulseOn by remember { mutableStateOf(false) }
    if (showPatterns) {
        GlyphAnimationPickerScreen(title = "Pattern", glyphEnabled = glyphEnabled,
            brightness = brightness, selectedPattern = pattern, bundledPatterns = bundledPatterns,
            assetCategory = "notification",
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

    SettingsPage(title = title, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(subtitle, style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
            GlyphOptionPreviewCard(illuminated = glyphEnabled && (if (playing) pulseOn else channelEnabled != false),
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
                        pulseOn = false
                        navigation.open("notification-editor-pattern")
                    })
                NotificationSettingRow(title = "Live Preview", summary = "Physical Glyphs and sound · Not connected yet",
                    enabled = false, index = 1, count = 3, onClick = {})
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
            Text("Visual demo only. Actual animation playback and notification integration will be added later.",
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
