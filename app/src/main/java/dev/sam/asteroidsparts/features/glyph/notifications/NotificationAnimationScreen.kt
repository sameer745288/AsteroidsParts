package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.engine.glyphAlertPreviewLevels
import dev.sam.asteroidsparts.features.glyph.calls.InstalledCallingApp
import dev.sam.asteroidsparts.features.glyph.calls.InstalledCallingApps
import dev.sam.asteroidsparts.features.glyph.data.AppNotificationRule
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import android.content.res.AssetManager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.features.glyph.animations.GlyphAnimationPickerScreen
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

/** Global notification settings. State is owned by CallsNotificationsScreen. */
@Composable
fun NotificationAnimationScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    syncWithNotificationSound: Boolean,
    onSyncChange: (Boolean) -> Unit,
    selectedPattern: String,
    onPatternChange: (String) -> Unit,
    reversed: Boolean,
    onReverseChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onEssentialNotifications: () -> Unit = {}
) {
    val navigation = LocalGlyphNavigation.current
    val showPatterns = navigation.has("notification-pattern")
    val context = LocalContext.current
    val repository = remember(context.applicationContext) { GlyphSettingsRepository.get(context) }
    val saved by repository.state.collectAsState()
    val settings = (saved as? GlyphSettingsState.Ready)?.settings
    val rules = settings?.notificationApps.orEmpty()
    fun updateRule(pkg: String, change: (AppNotificationRule) -> AppNotificationRule) {
        repository.submit { old -> old.copy(notificationApps = old.notificationApps +
            (pkg to change(old.notificationApps[pkg] ?: AppNotificationRule()))) }
    }
    if (navigation.has("notification-apps") && !navigation.has("notification-app")) {
        NotificationAppsScreen(
            rules = rules,
            globalPattern = selectedPattern,
            controlsEnabled = glyphEnabled && settings != null,
            onRuleChange = { pkg, value -> updateRule(pkg) { it.copy(enabled = value) } },
            onAppClick = { pkg -> navigation.open("notification-app", "pkg:$pkg") },
            onBack = { navigation.close() }
        )
        return
    }

    val needsApps = navigation.has("notification-app")
    val apps by produceState<List<InstalledCallingApp>?>(
        if (needsApps) InstalledCallingApps.cached(context) else null,
        context.applicationContext, needsApps
    ) {
        if (needsApps) value = InstalledCallingApps.list(context.applicationContext)
    }
    var playing by remember { mutableStateOf(false) }
    val assets = context.assets
    val patterns = remember(assets) { discoverNotificationPatterns(assets) }
    val colors = MaterialTheme.colorScheme
    val activeApp = navigation.value("notification-app")?.takeIf { it.startsWith("pkg:") }?.removePrefix("pkg:")
    if (navigation.has("notification-app")) {
        val app = apps?.firstOrNull { it.packageName == activeApp }
        if (app == null || settings == null) {
            SettingsPage(title = "Notification settings", onBack = { navigation.close() }) { padding ->
                Text(if (apps == null || settings == null) "Loading…" else "Application unavailable",
                    Modifier.padding(padding).padding(16.dp))
            }
        } else {
            NotificationAppSettingsScreen(app.label, app.packageName, glyphEnabled, brightness,
                rules[app.packageName] ?: AppNotificationRule(), selectedPattern, reversed, patterns,
                observedChannels = settings.notificationChannels[app.packageName].orEmpty(),
                onRuleChange = { change -> updateRule(app.packageName, change) }, onBack = { navigation.close() })
        }
        return
    }

    if (showPatterns) {
        GlyphAnimationPickerScreen(
            title = if (syncWithNotificationSound) "Pattern (Fallback)" else "Pattern",
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            selectedPattern = selectedPattern,
            bundledPatterns = patterns,
            assetCategory = "notification",
            reversePreview = reversed,
            onApply = { name ->
                onPatternChange(name)
                navigation.close()
            },
            onBack = { navigation.close() }
        )
        return
    }

    val previewLevels = glyphAlertPreviewLevels(
        playing, glyphEnabled, brightness, category = "notification", pattern = selectedPattern,
        sync = syncWithNotificationSound, reverse = reversed,
        onFinished = { playing = false }
    )

    SettingsPage(title = "Notifications", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GlyphOptionPreviewCard(
                illuminated = glyphEnabled && (playing || enabled),
                levels = previewLevels,
                brightness = brightness,
                playing = playing,
                previewEnabled = glyphEnabled,
                onPreview = { playing = !playing }
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(32.dp),
                color = if (enabled && glyphEnabled) colors.primaryContainer
                    else colors.settingsPreferenceBackground,
                contentColor = if (enabled && glyphEnabled) colors.onPrimaryContainer
                    else colors.onSurface
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .toggleable(value = enabled, enabled = glyphEnabled,
                            role = Role.Switch, onValueChange = onEnabledChange)
                        .heightIn(min = 68.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Glyph for notifications", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = null, enabled = glyphEnabled,
                        thumbContent = { Text(if (enabled) "✓" else "×",
                            style = MaterialTheme.typography.labelLarge) })
                }
            }
            SettingsGroup(title = "Animation") {
                SwitchPreference(
                    title = "Sync with notification sound",
                    summary = "Use embedded animation in preview when supported · live alerts use patterns",
                    checked = syncWithNotificationSound, enabled = glyphEnabled,
                    onCheckedChange = onSyncChange, index = 0, count = 4
                )
                NotificationSettingRow(
                    title = if (syncWithNotificationSound) "Pattern (Fallback)" else "Pattern",
                    summary = selectedPattern,
                    enabled = glyphEnabled, index = 1, count = 4,
                    onClick = {
                        playing = false
                        navigation.open("notification-pattern")
                    }
                )
                NotificationSettingRow(
                    title = "Live Preview",
                    summary = "Play with the current default notification sound",
                    enabled = glyphEnabled, index = 2, count = 4, onClick = { playing = !playing }
                )
                SwitchPreference(
                    title = "Reverse animation",
                    summary = "Play animation from end to beginning",
                    checked = reversed, enabled = glyphEnabled,
                    onCheckedChange = onReverseChange, index = 3, count = 4
                )
            }
            SettingsGroup(title = "Essential") {
                NotificationSettingRow(
                    title = "Essential Notifications",
                    summary = "Keep selected Glyph alerts lit until read or dismissed",
                    enabled = glyphEnabled,
                    onClick = {
                        playing = false

                        onEssentialNotifications()
                    }
                )
            }
            SettingsGroup(title = "Apps") {
                NotificationSettingRow(
                    title = "App-specific",
                    summary = "Choose allowed apps and individual animations",
                    enabled = glyphEnabled,
                    onClick = {
                        playing = false
                        navigation.open("notification-apps")
                    }
                )
            }
        }
    }

}

@Composable
internal fun NotificationSettingRow(
    title: String,
    summary: String,
    enabled: Boolean,
    onClick: () -> Unit,
    index: Int = 0,
    count: Int = 1
) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.38f
    Surface(modifier = Modifier.fillMaxWidth(), shape = preferenceShape(index, count),
        color = colors.settingsPreferenceBackground) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(enabled = enabled,
                role = Role.Button, onClick = onClick).heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface.copy(alpha = alpha))
                Text(summary, style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant.copy(alpha = alpha))
            }
            if (enabled) SettingsArrow()
        }
    }
}

/** Discover only bundled notification CSV names, without inventing missing assets. */
private fun discoverNotificationPatterns(assets: AssetManager): List<String> {
    fun walk(directory: String): List<String> =
        runCatching { assets.list(directory).orEmpty() }.getOrDefault(emptyArray<String>())
            .flatMap { child ->
                val path = "$directory/$child"
                if (child.endsWith(".csv", ignoreCase = true)) listOf(path)
                else walk(path)
            }
    return walk("glyph").filter { path ->
        val folders = path.substringBeforeLast('/').lowercase().split('/')
        folders.any { "notif" in it }
    }.map { it.substringAfterLast('/').substringBeforeLast('.') }
        .distinct().sortedBy { it.lowercase() }
}
