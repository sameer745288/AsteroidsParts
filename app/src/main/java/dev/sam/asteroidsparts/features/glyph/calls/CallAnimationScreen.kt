package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.engine.glyphAlertPreviewLevels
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
import dev.sam.asteroidsparts.features.glyph.alerts.CallsNotificationsScreen
import dev.sam.asteroidsparts.features.glyph.animations.GlyphAnimationPickerScreen
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.features.glyph.data.AppCallRule
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

/** Global call settings. State is owned by CallsNotificationsScreen. */
@Composable
fun CallAnimationScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    syncWithRingtone: Boolean,
    onSyncChange: (Boolean) -> Unit,
    selectedPattern: String,
    onPatternChange: (String) -> Unit,
    reversed: Boolean,
    onReverseChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val navigation = LocalGlyphNavigation.current
    val showPatterns = navigation.has("call-pattern")
    val showContacts = navigation.has("contacts")
    val context = LocalContext.current
    val repository = remember(context) { GlyphSettingsRepository.get(context) }
    val saved by repository.state.collectAsState()
    val rules = (saved as? GlyphSettingsState.Ready)?.settings?.appCalls.orEmpty()
    val ready = saved is GlyphSettingsState.Ready
    var installed by remember { mutableStateOf<List<InstalledCallingApp>>(emptyList()) }
    var appsLoaded by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    var appSearch by remember { mutableStateOf("") }
    LaunchedEffect(context) {
        installed = InstalledCallingApps.list(context)
        appsLoaded = true
    }
    val activePackage = navigation.value("call-app")?.takeIf { it.startsWith("pkg:") }?.removePrefix("pkg:")
    fun changeRule(pkg: String, change: (AppCallRule) -> AppCallRule) {
        repository.submit { settings -> settings.copy(appCalls = settings.appCalls +
            (pkg to change(settings.appCalls[pkg] ?: AppCallRule()))) }
    }
    var playing by remember { mutableStateOf(false) }
    val assets = LocalContext.current.assets
    val patterns = remember(assets) { discoverCallPatterns(assets) }
    val colors = MaterialTheme.colorScheme

    if (activePackage != null) {
        val app = installed.firstOrNull { it.packageName == activePackage }
        val rule = rules[activePackage] ?: AppCallRule()
        ThirdPartyCallAppScreen(
            app = app?.label ?: activePackage, glyphEnabled = glyphEnabled && ready && app != null,
            brightness = brightness, enabled = rule.enabled,
            pattern = rule.pattern, reversed = rule.reverse,
            configured = activePackage in rules, bundledPatterns = patterns,
            onEnabledChange = { value -> changeRule(activePackage) { it.copy(enabled = value) } },
            onPatternChange = { value -> changeRule(activePackage) { it.copy(pattern = value) } },
            onReverseChange = { value -> changeRule(activePackage) { it.copy(reverse = value) } },
            onDelete = {
                repository.submit { it.copy(appCalls = it.appCalls - activePackage) }
                navigation.close()
            },
            onBack = { navigation.close() }
        )
        return
    }

    if (showContacts) {
        ContactCallSettingsScreen(
            glyphEnabled = glyphEnabled, brightness = brightness,
            bundledPatterns = patterns, defaultPattern = selectedPattern,
            onBack = { navigation.close() }
        )
        return
    }

    if (showPatterns) {
        GlyphAnimationPickerScreen(
            title = if (syncWithRingtone) "Pattern (Fallback)" else "Pattern",
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            selectedPattern = selectedPattern,
            bundledPatterns = patterns,
            assetCategory = "call",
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
        playing, glyphEnabled, brightness, category = "call", pattern = selectedPattern,
        sync = syncWithRingtone, reverse = reversed,
        onFinished = { playing = false }
    )

    SettingsPage(title = "Calls", onBack = onBack) { padding ->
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
                    Text("Glyph for calls", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = null, enabled = glyphEnabled,
                        thumbContent = { Text(if (enabled) "✓" else "×",
                            style = MaterialTheme.typography.labelLarge) })
                }
            }
            SettingsGroup(title = "Animation") {
                SwitchPreference(
                    title = "Sync with ringtone",
                    summary = "Use embedded Glyph animation when supported",
                    checked = syncWithRingtone, enabled = glyphEnabled,
                    onCheckedChange = onSyncChange, index = 0, count = 4
                )
                CallSettingRow(
                    title = if (syncWithRingtone) "Pattern (Fallback)" else "Pattern",
                    summary = selectedPattern,
                    enabled = glyphEnabled, index = 1, count = 4,
                    onClick = {
                        playing = false
                        navigation.open("call-pattern")
                    }
                )
                CallSettingRow(
                    title = "Live Preview",
                    summary = "Play with the current default ringtone",
                    enabled = glyphEnabled, index = 2, count = 4, onClick = { playing = !playing }
                )
                SwitchPreference(
                    title = "Reverse animation",
                    summary = "Play animation from end to beginning",
                    checked = reversed, enabled = glyphEnabled,
                    onCheckedChange = onReverseChange, index = 3, count = 4
                )
            }
            Text("Clover supports custom CSV animations in /sdcard/Glyph/Call. Custom imports are not connected in this prototype yet.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            SettingsGroup(title = "Contacts") {
                CallSettingRow(title = "Contact-specific settings",
                    summary = "Choose a contact to set options for",
                    enabled = glyphEnabled, onClick = {
                        playing = false
                        navigation.open("contacts")
                    })
            }
            SettingsGroup(title = "Third-party apps") {
                val visible = installed.filter { app ->
                    (showAll || app.packageName in InstalledCallingApps.suggested || app.packageName in rules) &&
                        (app.label.contains(appSearch, ignoreCase = true) || app.packageName.contains(appSearch, ignoreCase = true))
                }
                visible.forEachIndexed { index, app ->
                    val rule = rules[app.packageName] ?: AppCallRule()
                    ThirdPartyCallAppRow(
                        app = app.label, packageName = app.packageName,
                        checked = rule.enabled, pattern = rule.pattern, reversed = rule.reverse,
                        glyphEnabled = glyphEnabled && ready, index = index, count = visible.size,
                        onCheckedChange = { value -> changeRule(app.packageName) { it.copy(enabled = value) } },
                        onClick = { playing = false; navigation.open("call-app", "pkg:${app.packageName}") }
                    )
                }
                if (visible.isEmpty()) Text(if (appsLoaded) "No matching apps" else "Loading apps…",
                    modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = { showAll = !showAll; appSearch = "" }) {
                Text(if (showAll) "Show suggested apps" else "Show all installed apps")
            }
            if (showAll) OutlinedTextField(value = appSearch, onValueChange = { appSearch = it },
                label = { Text("Search apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Enable individual apps to use their incoming call notifications. Notification access is required; app compatibility varies.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
            Text(if (glyphEnabled) "Incoming calls use embedded ringtone animations when available, or the selected fallback. Live Preview plays the fallback pattern."
                else "Turn on Glyph lights to use these settings.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
    }

}

@Composable
private fun CallSettingRow(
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

/** Discover only bundled call CSV names, without inventing missing assets. */
private fun discoverCallPatterns(assets: AssetManager): List<String> {
    fun walk(directory: String): List<String> =
        runCatching { assets.list(directory).orEmpty() }.getOrDefault(emptyArray<String>())
            .flatMap { child ->
                val path = "$directory/$child"
                if (child.endsWith(".csv", ignoreCase = true)) listOf(path)
                else walk(path)
            }
    return walk("glyph").filter { path ->
        val folders = path.substringBeforeLast('/').lowercase().split('/')
        folders.none { "notif" in it } && folders.any { "call" in it || "ringtone" in it || it == "ring" }
    }.map { it.substringAfterLast('/').substringBeforeLast('.') }
        .distinct().sortedBy { it.lowercase() }
}
