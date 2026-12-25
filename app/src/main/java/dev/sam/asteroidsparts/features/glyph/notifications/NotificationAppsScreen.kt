package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.calls.InstalledCallingApp
import dev.sam.asteroidsparts.features.glyph.animations.patternLabel
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.features.glyph.calls.InstalledAppIcons
import dev.sam.asteroidsparts.features.glyph.calls.InstalledCallingApps
import dev.sam.asteroidsparts.features.glyph.data.AppNotificationRule
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsBackButton
import dev.sam.asteroidsparts.ui.components.SettingsPageTitle
import dev.sam.asteroidsparts.ui.components.SettingsSwitch
import dev.sam.asteroidsparts.ui.components.preferenceShape
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.theme.settingsSearchBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Prepared, read-only display data. Rows never query the package manager. */
@Immutable
internal data class NotificationAppItem(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?
)

/** Load one snapshot off the main thread, before rendering any rows. */
@Composable
internal fun rememberNotificationApps(): State<List<NotificationAppItem>?> {
    val context = LocalContext.current.applicationContext
    return rememberAppItems { InstalledCallingApps.list(context) }
}

/** Loads the apps from [source] and their icons. A new [revision] reloads behind the current list. */
@Composable
internal fun rememberAppItems(
    revision: Int = 0,
    source: suspend () -> List<InstalledCallingApp>
): State<List<NotificationAppItem>?> {
    val context = LocalContext.current.applicationContext
    val configuration = LocalConfiguration.current
    val densityDpi = configuration.densityDpi
    val uiMode = configuration.uiMode
    val locale = configuration.locales.toLanguageTags()
    val sizePx = with(LocalDensity.current) { 40.dp.roundToPx().coerceAtLeast(1) }
    return produceState<List<NotificationAppItem>?>(null, context, densityDpi, uiMode, locale, sizePx, revision) {
        value = withContext(Dispatchers.IO) {
            source().map { app ->
                ensureActive()
                val key = InstalledAppIcons.Key(app.packageName, sizePx, densityDpi, uiMode)
                NotificationAppItem(app.packageName, app.label, InstalledAppIcons.load(context, key))
            }
        }
    }
}

@Composable
internal fun NotificationAppsScreen(
    rules: Map<String, AppNotificationRule>,
    globalPattern: String,
    controlsEnabled: Boolean,
    onRuleChange: (String, Boolean) -> Unit,
    onAppClick: (String) -> Unit,
    onBack: () -> Unit
) {
    val apps by rememberNotificationApps()
    AppSpecificScreen(
        apps = apps,
        noApps = "No apps installed",
        controlsEnabled = controlsEnabled,
        isChecked = { rules[it]?.enabled == true },
        summary = { rules[it]?.pattern?.let(::patternLabel) ?: "Default · ${patternLabel(globalPattern)}" },
        switchDescription = { "Allow $it notifications" },
        help = "Choose which apps use Glyph lights for notifications. AsteroidsParts needs notification access to see them. Silent, ongoing and call notifications, and those blocked by Do Not Disturb, don’t play an animation.",
        onCheckedChange = onRuleChange, onAppClick = onAppClick, onBack = onBack
    )
}

/**
 * Dedicated native subpage shared by Calls and Notifications. The search field never changes
 * list placement or identity. [apps] is null while loading. Apps in [first] lead the list; the
 * rest stay alphabetical. [noApps] is shown when there is nothing to search in the first place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppSpecificScreen(
    apps: List<NotificationAppItem>?,
    noApps: String,
    controlsEnabled: Boolean,
    isChecked: (String) -> Boolean,
    summary: (String) -> String,
    switchDescription: (String) -> String,
    help: String,
    onCheckedChange: (String, Boolean) -> Unit,
    onAppClick: (String) -> Unit,
    onBack: () -> Unit,
    first: Set<String> = emptySet()
) {
    var query by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val shown = remember(apps, query, first) {
        val term = query.trim()
        val matching = if (term.isEmpty()) apps.orEmpty() else apps.orEmpty().filter {
            it.label.contains(term, ignoreCase = true) ||
                it.packageName.contains(term, ignoreCase = true)
        }
        // Stable sort: alphabetical order is kept within both parts.
        matching.sortedBy { it.packageName !in first }
    }
    Scaffold(
        containerColor = colors.settingsPageBackground,
        topBar = {
            TopAppBar(
                title = { SettingsPageTitle("App-specific") },
                navigationIcon = { SettingsBackButton(onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.settingsPageBackground
                )
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
                .imePadding().padding(horizontal = 16.dp)
        ) {
            NotificationAppSearchBar(query = query, onQueryChange = { query = it })
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (apps == null || shown.isEmpty()) {
                    item(key = "notification-app-empty") {
                        if (apps == null) {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            Text(if (apps.isEmpty()) noApps else "No matching apps", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } else {
                    itemsIndexed(shown, key = { _, app -> app.packageName },
                        contentType = { _, _ -> "app" }) { index, app ->
                        NotificationAppRow(app = app,
                            checked = isChecked(app.packageName), summary = summary(app.packageName),
                            switchDescription = switchDescription(app.label),
                            glyphEnabled = controlsEnabled, index = index, count = shown.size,
                            onCheckedChange = { value -> onCheckedChange(app.packageName, value) },
                            onClick = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                onAppClick(app.packageName)
                            })
                    }
                }
                item(key = "notification-app-help") {
                    Text(help,
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun NotificationAppSearchBar(
    query: String,
    onQueryChange: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // Inline Material search field: no expanded overlay or floating label.
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .semantics { contentDescription = "Search apps" },
        placeholder = { Text("Search apps") },
        singleLine = true,
        shape = CircleShape,
        leadingIcon = {
            val tint = colors.onSurfaceVariant
            Canvas(Modifier.size(24.dp)) {
                val stroke = 2.dp.toPx()
                drawCircle(tint, radius = size.width * .26f,
                    center = Offset(size.width * .41f, size.height * .41f),
                    style = Stroke(width = stroke))
                drawLine(tint, Offset(size.width * .61f, size.height * .61f),
                    Offset(size.width * .83f, size.height * .83f),
                    strokeWidth = stroke, cap = StrokeCap.Round)
            }
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = {
                    onQueryChange("")
                },
                    modifier = Modifier.semantics { contentDescription = "Clear search" }) {
                    val tint = colors.onSurfaceVariant
                    Canvas(Modifier.size(24.dp)) {
                        val stroke = 2.dp.toPx()
                        drawLine(tint, Offset(size.width * .27f, size.height * .27f),
                            Offset(size.width * .73f, size.height * .73f), stroke, StrokeCap.Round)
                        drawLine(tint, Offset(size.width * .73f, size.height * .27f),
                            Offset(size.width * .27f, size.height * .73f), stroke, StrokeCap.Round)
                    }
                }
            }
        } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            focusManager.clearFocus()
            keyboard?.hide()
        }),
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

@Composable
private fun NotificationAppRow(
    app: NotificationAppItem, checked: Boolean, summary: String, switchDescription: String, glyphEnabled: Boolean,
    index: Int, count: Int, onCheckedChange: (Boolean) -> Unit, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (glyphEnabled) 1f else .38f
    val shape = remember(index == 0, index == count - 1) { preferenceShape(index, count) }
    Row(
        Modifier.fillMaxWidth().clip(shape).background(colors.settingsPreferenceBackground)
            .heightIn(min = 76.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 76.dp)
                .clickable(enabled = glyphEnabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (app.icon != null) {
                Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(40.dp))
            } else {
                Box(Modifier.size(40.dp).background(colors.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text(app.label.take(1), color = colors.onSecondaryContainer,
                        style = MaterialTheme.typography.titleMedium)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(app.label, style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface.copy(alpha = alpha), maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(if (checked) summary else "Off", style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant.copy(alpha = alpha), maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            SettingsArrow()
        }
        VerticalDivider(Modifier.height(36.dp), color = colors.outlineVariant)
        SettingsSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = glyphEnabled,
            modifier = Modifier.padding(horizontal = 12.dp)
                .semantics { contentDescription = switchDescription })
    }
}
