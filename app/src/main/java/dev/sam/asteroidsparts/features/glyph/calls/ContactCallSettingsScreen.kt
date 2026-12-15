package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.engine.GeneratedLibrary
import dev.sam.asteroidsparts.features.glyph.engine.glyphCardPreviewLevels
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import dev.sam.asteroidsparts.features.glyph.data.ContactCallRule
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.CancellationException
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
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSearchBackground
import dev.sam.asteroidsparts.features.glyph.animations.GlyphAnimationPickerScreen
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.features.glyph.navigation.currentGlyphSession
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

/** Real contacts, durable per-contact rules and the original native editor. */
@Composable
fun ContactCallSettingsScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    bundledPatterns: List<String>,
    defaultPattern: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { GlyphSettingsRepository.get(context) }
    val state by repository.state.collectAsState()
    val settings = (state as? GlyphSettingsState.Ready)?.settings
    val rules = settings?.contactCalls.orEmpty()
    fun available(name: String) = name in bundledPatterns || GeneratedLibrary.isId(name)
    var granted by remember { mutableStateOf(CallContacts.allowed(context)) }
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycle = (context as? LifecycleOwner)?.lifecycle
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = CallContacts.allowed(context)
                refresh++
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        refresh++
    }
    var contacts by remember { mutableStateOf<List<CallContact>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    LaunchedEffect(granted, refresh) {
        loadFailed = false
        if (!granted) { contacts = null; return@LaunchedEffect }
        try { contacts = CallContacts.list(context) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { contacts = null; loadFailed = true }
    }
    var query by rememberGlyphState("ContactCallSettingsScreen/query") { mutableStateOf("") }
    val navigation = LocalGlyphNavigation.current
    val session = currentGlyphSession()
    val activeKey = navigation.value("contact")?.takeIf { it.startsWith("key:") }?.removePrefix("key:")
    val draftKey = "ContactCallSettingsScreen/draft/${activeKey.orEmpty()}"
    var draftPattern by rememberGlyphState("$draftKey/pattern") { mutableStateOf("") }
    var draftReverse by rememberGlyphState("$draftKey/reverse") { mutableStateOf(false) }
    val showPatterns = navigation.has("contact-pattern")
    var confirmDelete by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    fun closeEditor() {
        confirmDelete = false
        navigation.close()
    }

    fun openEditor(contact: CallContact) {
        val key = "ContactCallSettingsScreen/draft/${contact.key}"
        val rule = rules[contact.key]
        session.state("$key/pattern") { mutableStateOf("") }.value =
            rule?.pattern?.takeIf { available(it) } ?: defaultPattern.takeIf { available(it) }
                ?: bundledPatterns.firstOrNull() ?: defaultPattern
        session.state("$key/reverse") { mutableStateOf(false) }.value = rule?.reverse ?: false
        navigation.open("contact", "key:${contact.key}")
    }

    if (activeKey != null && granted && settings != null && contacts != null) {
        val contact = contacts?.firstOrNull { it.key == activeKey }
        if (contact == null) {
            SettingsPage(title = "Contact unavailable", onBack = onBack) { padding ->
                Column(Modifier.padding(padding).padding(16.dp)) {
                    Text("This contact is no longer available.")
                    if (activeKey in rules) TextButton(onClick = {
                        repository.submit { it.copy(contactCalls = it.contactCalls - activeKey) }
                        closeEditor()
                    }) { Text("Delete saved settings") }
                }
            }
            return
        }
        if (draftPattern.isEmpty()) {
            val rule = rules[activeKey]
            val initial = rule?.pattern?.takeIf { available(it) }
                ?: defaultPattern.takeIf { available(it) }
                ?: bundledPatterns.firstOrNull() ?: defaultPattern
            LaunchedEffect(activeKey) { draftPattern = initial; draftReverse = rule?.reverse ?: false }
            SettingsPage(title = "Contact", onBack = onBack) { padding ->
                Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            return
        }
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
            configured = activeKey in rules,
            canSave = glyphEnabled && available(draftPattern),
            onPattern = { navigation.open("contact-pattern") },
            onReverse = { draftReverse = it },
            onSave = {
                val rule = ContactCallRule(draftPattern, draftReverse)
                repository.submit { it.copy(contactCalls = it.contactCalls + (activeKey to rule)) }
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
                        repository.submit { it.copy(contactCalls = it.contactCalls - activeKey) }
                        closeEditor()
                    }) { Text("Delete", color = colors.error) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
            )
        }
        return
    }

    if (navigation.has("contact") && activeKey == null) {
        SettingsPage(title = "Contact unavailable", onBack = onBack) { padding ->
            Text("Open the contact again from the contact list.", modifier = Modifier.padding(padding).padding(16.dp))
        }
        return
    }
    val matching = contacts.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
    val configured = matching.filter { it.key in rules }
    val other = matching.filter { it.key !in rules }

    SettingsPage(title = "Contacts", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when {
                !granted -> {
                    Text("Allow Contacts access to choose contact-specific Glyph animations.")
                    Button(onClick = { permission.launch(Manifest.permission.READ_CONTACTS) }) { Text("Allow contacts access") }
                }
                loadFailed -> {
                    Text("Unable to load contacts.")
                    TextButton(onClick = { refresh++ }) { Text("Retry") }
                }
                state is GlyphSettingsState.Unavailable -> Text("Glyph settings unavailable. Please try again.")
                contacts == null || settings == null -> CircularProgressIndicator()
                else -> {
                    ContactSearchBar(query = query, onQueryChange = { query = it })
                    if (configured.isNotEmpty()) {
                        SettingsGroup(title = "Configured contacts") {
                            configured.forEachIndexed { row, contact ->
                                val rule = rules.getValue(contact.key)
                                ContactPickerRow(name = contact.name,
                                    summary = rule.pattern + if (rule.reverse) " · Reversed" else "",
                                    index = row, count = configured.size, onClick = { openEditor(contact) })
                            }
                        }
                    }
                    if (other.isNotEmpty()) {
                        SettingsGroup(title = if (configured.isEmpty()) "All contacts" else "All other contacts") {
                            other.forEachIndexed { row, contact ->
                                ContactPickerRow(name = contact.name, summary = "Default",
                                    index = row, count = other.size, onClick = { openEditor(contact) })
                            }
                        }
                    }
                    if (matching.isEmpty()) Text("No matching contacts", color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp))
                }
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
    val previewLevels = glyphCardPreviewLevels(
        playing, glyphEnabled, brightness, category = "call", pattern = pattern, reverse = reversed,
        onFinished = { playing = false }
    )

    SettingsPage(title = name, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                GlyphOptionPreviewCard(
                    illuminated = glyphEnabled,
                    levels = previewLevels,
                    brightness = brightness, playing = playing,
                    previewEnabled = glyphEnabled, onPreview = { playing = !playing }
                )
                SettingsGroup(title = "Animation") {
                    ContactPickerRow(name = "Pattern", summary = pattern, index = 0, count = 3,
                        avatar = false, enabled = glyphEnabled, onClick = onPattern)
                    ContactPickerRow(name = "Live Preview", summary = "Play the selected Glyph pattern · Sound not connected",
                        index = 1, count = 3, avatar = false, enabled = glyphEnabled, onClick = { playing = !playing })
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
                Text("This pattern overrides the global call animation for $name. Uses this pattern when caller identification is available. Contact-specific patterns take priority over embedded ringtone animations.",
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
