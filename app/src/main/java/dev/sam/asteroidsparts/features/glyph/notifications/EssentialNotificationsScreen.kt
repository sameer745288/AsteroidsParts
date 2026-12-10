package dev.sam.asteroidsparts.features.glyph.notifications

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalContext
import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationRule
import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationTimeout
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import java.util.UUID
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSearchBackground
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.preferenceShape

private fun parseEssentialKeywords(raw: String): List<String> =
    raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

private fun essentialRuleSummary(rule: EssentialNotificationRule): String {
    val apps = when (rule.apps.size) {
        0 -> "Any application"
        1 -> "1 application"
        else -> "${rule.apps.size} applications"
    }
    val keywords = when (rule.keywords.size) {
        0 -> "Any keyword"
        1 -> "1 keyword"
        else -> "${rule.keywords.size} keywords"
    }
    return "$apps · $keywords"
}

@Composable
fun EssentialNotificationsScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { GlyphSettingsRepository.get(context) }
    val saved by repository.state.collectAsState()
    val ready = (saved as? GlyphSettingsState.Ready)?.settings
    var draftId by rememberGlyphState("EssentialNotificationsScreen/draftId") { mutableStateOf("") }
    val appSnapshot by rememberNotificationApps()
    val installedApps = remember(appSnapshot) { appSnapshot?.associateBy { it.packageName } }
    val navigation = LocalGlyphNavigation.current
    val editingIndex = navigation.index("essential-rule", -2) // -2 list, -1 new
    var draftName by rememberGlyphState("EssentialNotificationsScreen/draftName") { mutableStateOf("") }
    var draftKeywords by rememberGlyphState("EssentialNotificationsScreen/draftKeywords") { mutableStateOf("") }
    var draftApps by rememberGlyphState("EssentialNotificationsScreen/draftApps") { mutableStateOf(arrayListOf<String>()) }
    val pickingApps = navigation.has("essential-apps")
    var pickerApps by rememberGlyphState("EssentialNotificationsScreen/pickerApps") { mutableStateOf(arrayListOf<String>()) }
    var pickerQuery by rememberGlyphState("EssentialNotificationsScreen/pickerQuery") { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var showTimeout by rememberSaveable { mutableStateOf(false) }
    val rules = ready?.essentialRules.orEmpty()
    val appLabels = installedApps.orEmpty().mapValues { it.value.label }
    if (ready == null) {
        SettingsPage(title = "Essential Notifications", onBack = onBack) { padding ->
            Text(if (saved is GlyphSettingsState.Loading) "Loading rules…" else "Settings unavailable",
                modifier = Modifier.padding(padding).padding(24.dp))
        }
        return
    }
    val colors = MaterialTheme.colorScheme

    fun openEditor(index: Int) {
        val existing = rules.getOrNull(index)
        draftId = existing?.id ?: UUID.randomUUID().toString()
        draftName = existing?.name.orEmpty()
        draftKeywords = existing?.keywords?.joinToString(", ").orEmpty()
        draftApps = ArrayList(existing?.apps.orEmpty())
        confirmDelete = false
        navigation.open("essential-rule", index)
    }
    fun closeEditor() {
        confirmDelete = false
        navigation.close()
    }

    if (pickingApps) {
        EssentialAppPickerScreen(
            apps = installedApps,
            query = pickerQuery,
            onQueryChange = { pickerQuery = it },
            selected = pickerApps,
            onToggle = { app, checked ->
                pickerApps = ArrayList(pickerApps).apply {
                    if (checked && app !in this) add(app) else if (!checked) remove(app)
                }
            },
            onClear = { pickerApps = arrayListOf() },
            onDone = { draftApps = ArrayList(pickerApps.sorted()); navigation.close() },
            onBack = { navigation.close() }
        )
        return
    }

    if (editingIndex != -2) {
        val keywords = parseEssentialKeywords(draftKeywords)
        val editedRule = rules.firstOrNull { it.id == draftId }
        val existing = editingIndex >= 0 && editedRule != null
        val candidate = EssentialNotificationRule(draftId, draftName.trim(), draftApps.distinct().sorted(), keywords)
        val canSave = candidate.valid && (editingIndex == -1 || existing)

        SettingsPage(title = if (existing) "Edit rule" else "New rule", onBack = { closeEditor() }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("Choose which notifications should keep the Essential Glyph illuminated.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp))
                    SettingsGroup(title = "Rule details") {
                        EssentialPreferenceRow("Rule name", draftName.ifBlank { "Enter a name" }, 0, 3,
                            icon = EssentialIcon.Label, onClick = null,
                            editor = {
                                EssentialEditDialogTrigger("Rule name", draftName, "Enter a descriptive name", true) {
                                    draftName = it
                                }
                            })
                        EssentialPreferenceRow("Apps", if (draftApps.isEmpty()) "Any" else draftApps.joinToString(", ") { appLabels[it] ?: it },
                            1, 3, EssentialIcon.Apps, onClick = {
                                pickerApps = ArrayList(draftApps)
                                pickerQuery = ""
                                navigation.open("essential-apps")
                            })
                        EssentialPreferenceRow("Keywords", if (keywords.isEmpty()) "Any" else keywords.joinToString(", "),
                            2, 3, EssentialIcon.Keywords, onClick = null,
                            editor = {
                                EssentialEditDialogTrigger("Keywords", draftKeywords,
                                    "Separate each keyword with a comma", false) { draftKeywords = it }
                            })
                    }
                    Text("Leave Apps or Keywords empty to match Any for that field. A rule needs a name and at least one application or keyword.",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp))
                    if (existing) {
                        Surface(Modifier.fillMaxWidth(), shape = preferenceShape(0, 1),
                            color = colors.settingsPreferenceBackground, contentColor = colors.error) {
                            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { confirmDelete = true }
                                .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                EssentialSymbol(EssentialIcon.Delete, colors.error)
                                Text("Delete rule", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
                EssentialFooter("Save rule", canSave, onCancel = { closeEditor() }, onConfirm = {
                    if (canSave) {
                        val creating = editingIndex == -1
                        repository.submit { old ->
                            val updated = if (creating) {
                                if (old.essentialRules.any { it.id == candidate.id }) old.essentialRules
                                else old.essentialRules + candidate
                            } else old.essentialRules.map { if (it.id == candidate.id) candidate else it }
                            old.copy(essentialRules = updated)
                        }
                        closeEditor()
                    }
                })
            }
        }
        if (confirmDelete && existing) {
            AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground, onDismissRequest = { confirmDelete = false },
                title = { Text("Delete rule?") },
                text = { Text("Delete ${editedRule?.name.orEmpty()}? This removes the saved rule.") },
                confirmButton = { TextButton(onClick = {
                    val id = draftId
                    repository.submit { old -> old.copy(essentialRules = old.essentialRules.filterNot { it.id == id }) }
                    closeEditor()
                }) { Text("Delete", color = colors.error) } },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
        }
        return
    }

    SettingsPage(title = "Essential Notifications", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(Modifier.fillMaxWidth(), shape = preferenceShape(0, 1),
                    color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        EssentialSymbol(EssentialIcon.Bell, colors.onSecondaryContainer, Modifier.size(32.dp))
                        Text("Never miss what matters", style = MaterialTheme.typography.titleLarge)
                        Text("The Essential Glyph stays lit until matching notifications are read, dismissed or reach the lighting timeout.",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                SettingsGroup(title = "Lighting") {
                    EssentialPreferenceRow("Persistent lighting timeout", ready.essentialTimeout.label,
                        0, 1, EssentialIcon.Timer, onClick = { showTimeout = true })
                }
                if (rules.isEmpty()) {
                    Surface(Modifier.fillMaxWidth(), color = colors.settingsPreferenceBackground,
                        shape = preferenceShape(0, 1)) {
                        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EssentialSymbol(EssentialIcon.Label, colors.onSurfaceVariant, Modifier.size(36.dp))
                            Text("No rules", style = MaterialTheme.typography.titleMedium)
                            Text("Add a rule to choose your important notifications.",
                                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                } else {
                    SettingsGroup(title = "Rules") {
                        rules.forEachIndexed { index, rule ->
                            EssentialPreferenceRow(rule.name, essentialRuleSummary(rule), index, rules.size,
                                EssentialIcon.Label, onClick = { openEditor(index) })
                        }
                    }
                }
                Text("Rules are saved on this device. The timeout starts when a notification is posted or updated.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp))
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterEnd) {
                ExtendedFloatingActionButton(onClick = { openEditor(-1) },
                    icon = { EssentialSymbol(EssentialIcon.Add, MaterialTheme.colorScheme.onPrimaryContainer) },
                    text = { Text("Add rule") })
            }
        }
    }
    if (showTimeout) {
        AlertDialog(onDismissRequest = { showTimeout = false },
            title = { Text("Persistent lighting timeout") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                    EssentialNotificationTimeout.entries.forEach { timeout ->
                        Row(Modifier.fillMaxWidth().selectable(selected = ready.essentialTimeout == timeout, role = Role.RadioButton) {
                            repository.submit { it.copy(essentialTimeout = timeout) }
                            showTimeout = false
                        }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RadioButton(selected = ready.essentialTimeout == timeout, onClick = null)
                            Text(timeout.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { showTimeout = false }) { Text("Cancel") } })
    }
}

@Composable
private fun EssentialAppPickerScreen(
    apps: Map<String, NotificationAppItem>?,
    query: String,
    onQueryChange: (String) -> Unit,
    selected: List<String>,
    onToggle: (String, Boolean) -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val available = apps.orEmpty() + selected.filterNot { it in apps.orEmpty() }.associateWith { NotificationAppItem(it, it, null) }
    val matching = available.entries.filter { (pkg, label) ->
        label.label.contains(query.trim(), ignoreCase = true) || pkg.contains(query.trim(), ignoreCase = true)
    }.sortedWith(compareBy({ it.value.label.lowercase() }, { it.key }))

    SettingsPage(title = "Select applications", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EssentialSearchBar(query, onQueryChange)
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (selected.isEmpty()) "Any application" else "${selected.size} selected",
                        style = MaterialTheme.typography.labelLarge, color = colors.primary,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onClear, enabled = selected.isNotEmpty()) { Text("Clear all") }
                }
                Text(if (apps == null) "Loading applications…" else "Choose installed applications", style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                itemsIndexed(matching, key = { _, app -> app.key }) { index, app ->
                    val checked = app.key in selected
                    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, matching.size),
                        color = if (checked) colors.secondaryContainer else colors.settingsPreferenceBackground) {
                        Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                            onValueChange = { onToggle(app.key, it) }).heightIn(min = 70.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            val icon = app.value.icon
                            if (icon != null) {
                                Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(40.dp))
                            } else {
                                Surface(Modifier.size(40.dp), shape = CircleShape,
                                    color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(app.value.label.take(1), style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(app.value.label, style = MaterialTheme.typography.titleMedium,
                                    color = if (checked) colors.onSecondaryContainer else colors.onSurface)
                                Text(app.key, style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                            }
                            Checkbox(checked = checked, onCheckedChange = null)
                        }
                    }
                }
                if (apps != null && matching.isEmpty()) item {
                    Text("No matching applications", modifier = Modifier.padding(12.dp), color = colors.onSurfaceVariant)
                }
            }
            EssentialFooter("Done", true, onBack, onDone)
        }
    }
}

@Composable
private fun EssentialFooter(label: String, enabled: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.settingsPageBackground, tonalElevation = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
            Button(onClick = onConfirm, enabled = enabled, modifier = Modifier.weight(1f)) { Text(label) }
        }
    }
}

@Composable
private fun EssentialPreferenceRow(title: String, summary: String, index: Int, count: Int,
    icon: EssentialIcon, onClick: (() -> Unit)?, editor: (@Composable () -> Unit)? = null) {
    // For text-edit rows, the trigger owns the clickable surface and dialog.
    if (editor != null) {
        editor()
        return
    }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, count), color = colors.settingsPreferenceBackground) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onClick?.invoke() }
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            EssentialSymbol(icon, colors.onSurfaceVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            SettingsArrow()
        }
    }
}

@Composable
private fun EssentialEditDialogTrigger(title: String, value: String, hint: String,
    singleLine: Boolean, onApply: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    val name = title == "Rule name"
    EssentialPreferenceRow(title, value.ifBlank { if (name) "Enter a name" else "Any" },
        if (name) 0 else 2, 3, if (name) EssentialIcon.Label else EssentialIcon.Keywords,
        onClick = { draft = value; open = true })
    if (open) AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground, onDismissRequest = { open = false }, title = { Text(title) },
        text = {
            OutlinedTextField(value = draft, onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(), label = { Text(title) },
                supportingText = { Text(hint) }, singleLine = singleLine)
        },
        confirmButton = { TextButton(onClick = { onApply(draft); open = false }) { Text("OK") } },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } })
}

@Composable
private fun EssentialSearchBar(query: String, onQueryChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    TextField(value = query, onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .semantics { contentDescription = "Search apps" },
        placeholder = { Text("Search apps") }, singleLine = true, shape = CircleShape,
        leadingIcon = {
            Canvas(Modifier.size(24.dp)) {
                val stroke = 2.dp.toPx()
                drawCircle(colors.onSurfaceVariant, radius = size.width * .26f,
                    center = Offset(size.width * .41f, size.height * .41f), style = Stroke(stroke))
                drawLine(colors.onSurfaceVariant, Offset(size.width * .61f, size.height * .61f),
                    Offset(size.width * .83f, size.height * .83f), stroke, StrokeCap.Round)
            }
        },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onQueryChange("") }, modifier = Modifier.semantics {
                contentDescription = "Clear search"
            }) { Text("×") } }
        } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = TextFieldDefaults.colors(focusedContainerColor = colors.settingsSearchBackground,
            unfocusedContainerColor = colors.settingsSearchBackground, focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent))
}

private enum class EssentialIcon { Bell, Label, Apps, Keywords, Add, Delete, Timer }

@Composable
private fun EssentialSymbol(icon: EssentialIcon, color: Color, modifier: Modifier = Modifier.size(24.dp)) {
    val path = when (icon) {
        EssentialIcon.Bell -> "M12 22c1.1 0 2-.9 2-2h-4c0 1.1.9 2 2 2zM18 16v-5c0-3.1-1.6-5.6-4.5-6.3V4a1.5 1.5 0 0 0-3 0v.7C7.6 5.4 6 7.9 6 11v5l-2 2v1h16v-1z"
        EssentialIcon.Label -> "M3 5h12l6 7-6 7H3z"
        EssentialIcon.Apps -> "M4 4h4v4H4zM10 4h4v4h-4zM16 4h4v4h-4zM4 10h4v4H4zM10 10h4v4h-4zM16 10h4v4h-4zM4 16h4v4H4zM10 16h4v4h-4zM16 16h4v4h-4z"
        EssentialIcon.Keywords -> "M6 3h2v4h8V3h2v4h3v2h-3v6h3v2h-3v4h-2v-4H8v4H6v-4H3v-2h3V9H3V7h3zM8 9v6h8V9z"
        EssentialIcon.Add -> "M11 4h2v7h7v2h-7v7h-2v-7H4v-2h7z"
        EssentialIcon.Delete -> "M6 7h12l-1 14H7zM9 3h6v2h5v2H4V5h5z"
        EssentialIcon.Timer -> "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM12 4a8 8 0 1 1 0 16 8 8 0 0 1 0-16zM11 6h2v6l4 2-1 1.7-5-3z"
    }
    val vector = remember(icon) {
        androidx.compose.ui.graphics.vector.ImageVector.Builder(icon.name, 24.dp, 24.dp, 24f, 24f)
            .addPath(pathData = androidx.compose.ui.graphics.vector.PathParser().parsePathString(path).toNodes(),
                fill = androidx.compose.ui.graphics.SolidColor(Color.Black)).build()
    }
    Icon(imageVector = vector, contentDescription = null, tint = color, modifier = modifier)
}
