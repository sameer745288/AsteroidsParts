package dev.sam.asteroidsparts

import android.content.res.AssetManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import kotlinx.coroutines.delay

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
    var showPatterns by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var pulseOn by remember { mutableStateOf(false) }
    val assets = LocalContext.current.assets
    val patterns = remember(assets) { discoverCallPatterns(assets) }
    val colors = MaterialTheme.colorScheme

    // Temporary demonstration only, not CSV playback or ringtone synchronization.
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

    BackHandler(onBack = onBack)

    SettingsPage(title = "Call animation", onBack = onBack) { padding ->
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
                    else colors.surfaceContainerHigh,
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
                    Text("Enable call animation", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = null, enabled = glyphEnabled,
                        thumbContent = { Text(if (enabled) "✓" else "×",
                            style = MaterialTheme.typography.labelLarge) })
                }
            }
            SettingsGroup(title = "Animation") {
                SwitchPreference(
                    title = "Sync with ringtone",
                    summary = "Use animation from ringtone (when available)",
                    checked = syncWithRingtone, enabled = glyphEnabled,
                    onCheckedChange = onSyncChange, index = 0, count = 4
                )
                CallSettingRow(
                    title = if (syncWithRingtone) "Pattern (Fallback)" else "Pattern",
                    summary = selectedPattern,
                    enabled = glyphEnabled, index = 1, count = 4,
                    onClick = { showPatterns = true }
                )
                CallSettingRow(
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
            Text("Clover supports custom CSV animations in /sdcard/Glyph/Call. Custom imports are not connected in this prototype yet.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            SettingsGroup(title = "Contacts") {
                CallSettingRow(title = "Contact-specific settings",
                    summary = "Choose a contact to set options for · Coming next",
                    enabled = false, onClick = {})
            }
            SettingsGroup(title = "Third-party apps") {
                Text("App-specific call settings will be connected after the animation player.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
            Text(if (glyphEnabled) "The play button currently demonstrates the preview interface. Selected CSV playback, ringtone synchronization and hardware control are not connected yet."
                else "Turn on Glyph lights to use these settings.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
    }

    if (showPatterns) {
        AlertDialog(
            onDismissRequest = { showPatterns = false },
            title = { Text(if (syncWithRingtone) "Pattern (Fallback)" else "Pattern") },
            text = {
                Column(Modifier.heightIn(max = 352.dp).verticalScroll(rememberScrollState())) {
                    if (patterns.isEmpty()) {
                        Text("No call CSV files found in assets/glyph. Check the copied Clover call assets.")
                    } else {
                        patterns.forEach { name ->
                            Row(
                                Modifier.fillMaxWidth().selectable(
                                    selected = name == selectedPattern, role = Role.RadioButton,
                                    onClick = { onPatternChange(name); showPatterns = false }
                                ).heightIn(min = 48.dp).padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                RadioButton(selected = name == selectedPattern, onClick = null)
                                Text(name, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPatterns = false }) { Text("Close") } }
        )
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
        color = colors.surfaceContainerHigh) {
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
