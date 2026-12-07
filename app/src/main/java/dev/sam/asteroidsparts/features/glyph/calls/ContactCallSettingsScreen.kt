package dev.sam.asteroidsparts.features.glyph.calls

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSearchBackground
import dev.sam.asteroidsparts.features.glyph.animations.GlyphAnimationPickerScreen
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

// Fictional contacts only. Replace with a real contacts repository in the functionality phase.
private data class DemoCallContact(val name: String)
private val demoCallContacts = listOf("Alex", "Jamie", "Jordan", "Morgan", "Taylor", "Casey")
    .sorted().map(::DemoCallContact)

/** UI-only contact picker and editor. No ContactsContract access or hardware writes. */
@Composable
fun ContactCallSettingsScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    bundledPatterns: List<String>,
    defaultPattern: String,
    onBack: () -> Unit
) {
    // Saveable arrays keep the prototype's settings independent for each sample contact.
    // Empty pattern = no override; use global call settings.
    var savedPatterns by rememberGlyphState("ContactCallSettingsScreen/savedPatterns") {
        mutableStateOf(ArrayList(List(demoCallContacts.size) { "" }))
    }
    var savedReversed by rememberGlyphState("ContactCallSettingsScreen/savedReversed") {
        mutableStateOf(ArrayList(List(demoCallContacts.size) { false }))
    }
    var query by rememberGlyphState("ContactCallSettingsScreen/query") { mutableStateOf("") }
    val navigation = LocalGlyphNavigation.current
    val activeIndex = navigation.index("contact", -1)
    var draftPattern by rememberGlyphState("ContactCallSettingsScreen/draftPattern") { mutableStateOf("") }
    var draftReverse by rememberGlyphState("ContactCallSettingsScreen/draftReverse") { mutableStateOf(false) }
    val showPatterns = navigation.has("contact-pattern")
    var confirmDelete by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    fun closeEditor() {
        confirmDelete = false
        navigation.close()
    }

    fun openEditor(index: Int) {
        draftPattern = savedPatterns[index].ifEmpty {
            defaultPattern.takeIf { it in bundledPatterns }
                ?: bundledPatterns.firstOrNull() ?: defaultPattern
        }
        draftReverse = savedReversed[index]
        navigation.open("contact", index)
    }

    if (activeIndex in demoCallContacts.indices) {
        val index = activeIndex
        val contact = demoCallContacts[index]
        if (showPatterns) {
            GlyphAnimationPickerScreen(
                title = "Pattern",
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                selectedPattern = draftPattern,
                bundledPatterns = bundledPatterns,
                assetCategory = "call",
                reversePreview = draftReverse,
                onApply = { draftPattern = it; navigation.close() },
                onBack = { navigation.close() }
            )
            return
        }

        ContactAnimationEditor(
            name = contact.name,
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            pattern = draftPattern,
            reversed = draftReverse,
            configured = savedPatterns[index].isNotEmpty(),
            canSave = glyphEnabled && draftPattern in bundledPatterns,
            onPattern = { navigation.open("contact-pattern") },
            onReverse = { draftReverse = it },
            onSave = {
                savedPatterns = ArrayList(savedPatterns).apply { set(index, draftPattern) }
                savedReversed = ArrayList(savedReversed).apply { set(index, draftReverse) }
                closeEditor()
            },
            onDelete = { confirmDelete = true },
            onBack = { closeEditor() }
        )
        if (confirmDelete) {
            AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
                onDismissRequest = { confirmDelete = false },
                title = { Text("Delete settings?") },
                text = { Text("${contact.name} will use the global call animation again.") },
                confirmButton = {
                    TextButton(onClick = {
                        savedPatterns = ArrayList(savedPatterns).apply { set(index, "") }
                        savedReversed = ArrayList(savedReversed).apply { set(index, false) }
                        closeEditor()
                    }) { Text("Delete", color = colors.error) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
            )
        }
        return
    }

    val matching = demoCallContacts.indices.filter {
        demoCallContacts[it].name.contains(query.trim(), ignoreCase = true)
    }
    val configured = matching.filter { savedPatterns[it].isNotEmpty() }
    val other = matching.filter { savedPatterns[it].isEmpty() }

    SettingsPage(title = "Contacts", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ContactSearchBar(query = query, onQueryChange = { query = it })
            Text("Sample contacts · UI preview", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
            if (configured.isNotEmpty()) {
                SettingsGroup(title = "Configured contacts") {
                    configured.forEachIndexed { row, index ->
                        ContactPickerRow(
                            name = demoCallContacts[index].name,
                            summary = savedPatterns[index] + if (savedReversed[index]) " · Reversed" else "",
                            index = row, count = configured.size,
                            onClick = { openEditor(index) }
                        )
                    }
                }
            }
            if (other.isNotEmpty()) {
                SettingsGroup(title = if (configured.isEmpty()) "All contacts" else "All other contacts") {
                    other.forEachIndexed { row, index ->
                        ContactPickerRow(name = demoCallContacts[index].name, summary = "Default",
                            index = row, count = other.size, onClick = { openEditor(index) })
                    }
                }
            }
            if (matching.isEmpty()) {
                Text("No matching contacts", color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
    }
}

@Composable
private fun ContactAnimationEditor(
    name: String,
    glyphEnabled: Boolean,
    brightness: Float,
    pattern: String,
    reversed: Boolean,
    configured: Boolean,
    canSave: Boolean,
    onPattern: () -> Unit,
    onReverse: (Boolean) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var playing by remember { mutableStateOf(false) }
    var pulseOn by remember { mutableStateOf(false) }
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

    SettingsPage(title = name, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                GlyphOptionPreviewCard(
                    illuminated = glyphEnabled && (if (playing) pulseOn else true),
                    brightness = brightness, playing = playing,
                    previewEnabled = glyphEnabled, onPreview = { playing = !playing }
                )
                SettingsGroup(title = "Animation") {
                    ContactPickerRow(name = "Pattern", summary = pattern, index = 0, count = 3,
                        avatar = false, enabled = glyphEnabled, onClick = onPattern)
                    ContactPickerRow(name = "Live Preview", summary = "Physical Glyphs and sound · Not connected yet",
                        index = 1, count = 3, avatar = false, enabled = false, onClick = {})
                    SwitchPreference(title = "Reverse animation", summary = "Play animation from end to beginning",
                        checked = reversed, enabled = glyphEnabled, onCheckedChange = onReverse,
                        index = 2, count = 3)
                }
                if (configured) {
                    Surface(modifier = Modifier.fillMaxWidth(), shape = preferenceShape(0, 1),
                        color = colors.settingsPreferenceBackground, contentColor = colors.error) {
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onDelete)
                            .heightIn(min = 64.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Delete settings", style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f))
                            SettingsArrow()
                        }
                    }
                }
                Text("This pattern overrides the global call animation for $name. Preview is a visual demo only.",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp))
            }
            Surface(color = colors.settingsPageBackground, tonalElevation = 0.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(onClick = onSave, enabled = canSave, modifier = Modifier.weight(1f)) {
                        Text("Save settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactPickerRow(
    name: String, summary: String, index: Int, count: Int,
    avatar: Boolean = true, enabled: Boolean = true, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else .38f
    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, count),
        color = colors.settingsPreferenceBackground) {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (avatar) {
                Surface(Modifier.size(40.dp), shape = CircleShape,
                    color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(name.take(1), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = colors.onSurface.copy(alpha = alpha))
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant.copy(alpha = alpha))
            }
            if (enabled) SettingsArrow()
        }
    }
}

@Composable
private fun ContactSearchBar(query: String, onQueryChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    TextField(value = query, onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .semantics { contentDescription = "Search contacts" },
        placeholder = { Text("Search contacts") }, singleLine = true, shape = CircleShape,
        leadingIcon = {
            val tint = colors.onSurfaceVariant
            Canvas(Modifier.size(24.dp)) {
                val stroke = 2.dp.toPx()
                drawCircle(tint, radius = size.width * .26f,
                    center = Offset(size.width * .41f, size.height * .41f), style = Stroke(stroke))
                drawLine(tint, Offset(size.width * .61f, size.height * .61f),
                    Offset(size.width * .83f, size.height * .83f), stroke, StrokeCap.Round)
            }
        },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onQueryChange("") },
                modifier = Modifier.semantics { contentDescription = "Clear search" }) { Text("×") } }
        } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.settingsSearchBackground,
            unfocusedContainerColor = colors.settingsSearchBackground,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent
        )
    )
}
