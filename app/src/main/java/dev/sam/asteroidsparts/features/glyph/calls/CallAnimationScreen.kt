package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.animations.patternSummary
import dev.sam.asteroidsparts.features.glyph.animations.patternLabel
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
import dev.sam.asteroidsparts.features.glyph.notifications.AppSpecificScreen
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
        val state = rememberCallApp(activePackage)
        if (state !is CallAppState.Available) {
            CallAppUnavailableScreen(loading = state == CallAppState.Loading, onBack = { navigation.close() })
            return
        }
        val rule = rules[activePackage] ?: AppCallRule()
        ThirdPartyCallAppScreen(
            app = state.app.label, glyphEnabled = glyphEnabled && ready,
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

    if (navigation.has("call-apps")) {
        val callApps by rememberCallApps()
        AppSpecificScreen(
            apps = callApps,
            noApps = "No supported calling apps installed",
            controlsEnabled = glyphEnabled && ready,
            isChecked = { rules[it]?.enabled == true },
            summary = { pkg ->
                val rule = rules[pkg] ?: AppCallRule()
                patternSummary(rule.pattern, rule.reverse)
            },
            switchDescription = { "Enable $it call animation" },
            help = "Choose which apps use Glyph lights for incoming calls. AsteroidsParts needs notification access to see them. Only apps with supported voice or video calls are listed.",
            onCheckedChange = { pkg, value -> changeRule(pkg) { it.copy(enabled = value) } },
            onAppClick = { pkg -> navigation.open("call-app", "pkg:$pkg") },
            onBack = { navigation.close() },
            first = CallAppEligibility.supported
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
                    summary = "Use the ringtone’s own animation when it has one",
                    checked = syncWithRingtone, enabled = glyphEnabled,
                    onCheckedChange = onSyncChange, index = 0, count = 3
                )
                CallSettingRow(
                    title = if (syncWithRingtone) "Pattern (Fallback)" else "Pattern",
                    summary = patternLabel(selectedPattern),
                    enabled = glyphEnabled, index = 1, count = 3,
                    onClick = {
                        playing = false
                        navigation.open("call-pattern")
                    }
                )
                SwitchPreference(
                    title = "Reverse animation",
                    summary = "Play animation from end to beginning",
                    checked = reversed, enabled = glyphEnabled,
                    onCheckedChange = onReverseChange, index = 2, count = 3
                )
            }
            SettingsGroup(title = "Contacts") {
                CallSettingRow(title = "Contact-specific settings",
                    summary = "Choose an animation for each contact",
                    enabled = glyphEnabled, onClick = {
                        playing = false
                        navigation.open("contacts")
                    })
            }
            SettingsGroup(title = "Apps") {
                CallSettingRow(title = "App-specific",
                    summary = "Choose which apps use Glyph lights for incoming calls",
                    enabled = glyphEnabled, onClick = {
                        playing = false
                        navigation.open("call-apps")
                    })
            }
            Text(if (glyphEnabled) "If your ringtone has no Glyph animation, calls play the pattern you choose here."
                else "Turn on Glyph lights to use these settings.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
    }

}

/** Covers the short check and an app that was removed, disabled or is not a supported calling app. */
@Composable
private fun CallAppUnavailableScreen(loading: Boolean, onBack: () -> Unit) {
    SettingsPage(title = "App-specific", onBack = onBack) { padding ->
        if (!loading) {
            Text("This app isn’t available for call animations.",
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(padding).padding(horizontal = 24.dp, vertical = 16.dp))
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
