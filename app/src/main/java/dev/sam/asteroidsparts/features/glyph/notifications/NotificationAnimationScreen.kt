package dev.sam.asteroidsparts.features.glyph.notifications

import android.content.res.AssetManager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.features.glyph.alerts.CallsNotificationsScreen
import dev.sam.asteroidsparts.features.glyph.animations.GlyphAnimationPickerScreen
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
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
    val activeApp = navigation.index("notification-app", -1)
    var appEnabled by rememberGlyphState("NotificationAnimationScreen/appEnabled") {
        mutableStateOf(ArrayList(List(demoNotificationApps.size) { true }))
    }
    var appSummaries by rememberGlyphState("NotificationAnimationScreen/appSummaries") {
        mutableStateOf(ArrayList(List(demoNotificationApps.size) { "Sharp" }))
    }
    var playing by remember { mutableStateOf(false) }
    var pulseOn by remember { mutableStateOf(false) }
    val assets = LocalContext.current.assets
    val patterns = remember(assets) { discoverNotificationPatterns(assets) }
    val colors = MaterialTheme.colorScheme

    if (activeApp in demoNotificationApps.indices) {
        val index = activeApp
        NotificationAppSettingsScreen(
            app = demoNotificationApps[index],
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            enabled = appEnabled[index],
            onEnabledChange = { value ->
                appEnabled = ArrayList(appEnabled).apply { set(index, value) }
            },
            bundledPatterns = patterns,
            onSummaryChange = { summary ->
                if (appSummaries[index] != summary) {
                    appSummaries = ArrayList(appSummaries).apply { set(index, summary) }
                }
            },
            onBack = { navigation.close() }
        )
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

    // Temporary demonstration only, not CSV playback or notification sound synchronization.
    LaunchedEffect(playing, glyphEnabled, selectedPattern, reversed) {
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

    SettingsPage(title = "Notifications", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GlyphOptionPreviewCard(
                illuminated = glyphEnabled && if (playing) pulseOn else enabled,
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
                    summary = "Use animation from notification sound (when available)",
                    checked = syncWithNotificationSound, enabled = glyphEnabled,
                    onCheckedChange = onSyncChange, index = 0, count = 4
                )
                NotificationSettingRow(
                    title = if (syncWithNotificationSound) "Pattern (Fallback)" else "Pattern",
                    summary = selectedPattern,
                    enabled = glyphEnabled, index = 1, count = 4,
                    onClick = {
                        playing = false
                        pulseOn = false
                        navigation.open("notification-pattern")
                    }
                )
                NotificationSettingRow(
                    title = "Live Preview",
                    summary = "Preview on the physical Glyph lights with sound — ROM integration pending",
                    enabled = false, index = 2, count = 4, onClick = {}
                )
                SwitchPreference(
                    title = "Reverse animation",
                    summary = "Play animation from end to beginning",
                    checked = reversed, enabled = glyphEnabled,
                    onCheckedChange = onReverseChange, index = 3, count = 4
                )
            }
            Text("Clover supports custom CSV animations in /sdcard/Glyph/Notifications. Custom imports are not connected in this prototype yet.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            SettingsGroup(title = "Essential") {
                NotificationSettingRow(
                    title = "Essential Notifications",
                    summary = "Keep selected Glyph alerts lit until read or dismissed",
                    enabled = glyphEnabled,
                    onClick = {
                        playing = false
                        pulseOn = false
                        onEssentialNotifications()
                    }
                )
            }
            SettingsGroup(title = "Apps to allow") {
                demoNotificationApps.forEachIndexed { index, app ->
                    NotificationAppRow(
                        app = app, checked = appEnabled[index], summary = appSummaries[index],
                        glyphEnabled = glyphEnabled, index = index,
                        count = demoNotificationApps.size,
                        onCheckedChange = { value ->
                            appEnabled = ArrayList(appEnabled).apply { set(index, value) }
                        },
                        onClick = {
                            playing = false
                            pulseOn = false
                            navigation.open("notification-app", index)
                        }
                    )
                }
            }
            Text("Sample apps for UI testing; installed app discovery will be added later.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
            Text(if (glyphEnabled) "The play button currently demonstrates the preview interface. Selected CSV playback, notification sound synchronization and hardware control are not connected yet."
                else "Turn on Glyph lights to use these settings.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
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

// Illustrative entries, not discovered installed applications.
private val demoNotificationApps = listOf("Gmail", "Messages", "Signal", "Telegram", "WhatsApp")

@Composable
private fun NotificationAppRow(
    app: String, checked: Boolean, summary: String, glyphEnabled: Boolean,
    index: Int, count: Int, onCheckedChange: (Boolean) -> Unit, onClick: () -> Unit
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
                Surface(Modifier.size(40.dp), shape = CircleShape,
                    color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(app.take(1), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(app, style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface.copy(alpha = alpha))
                    Text(if (checked) summary else "Off",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant.copy(alpha = alpha))
                }
                SettingsArrow()
            }
            VerticalDivider(Modifier.height(36.dp), color = colors.outlineVariant)
            Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Switch(checked = checked, onCheckedChange = onCheckedChange,
                    enabled = glyphEnabled,
                    modifier = Modifier.semantics { contentDescription = "Allow $app notifications" },
                    thumbContent = { Text(if (checked) "✓" else "×",
                        style = MaterialTheme.typography.labelLarge) })
            }
        }
    }
}
