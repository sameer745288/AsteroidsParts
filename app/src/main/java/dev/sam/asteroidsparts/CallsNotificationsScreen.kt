package dev.sam.asteroidsparts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class AlertCategory { Calls, Notifications }

private enum class AlertRoute(val title: String) {
    Overview("Calls & notifications"),
    Calls("Calls"),
    Notifications("Notifications"),
    Essential("Essential Notifications")
}

// Prototype UI. These states do not yet write to the ROM's Glyph settings.
@Composable
fun CallsNotificationsScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    category: AlertCategory,
    onBack: () -> Unit
) {
    var callEnabled by rememberSaveable { mutableStateOf(false) }
    var notificationEnabled by rememberSaveable { mutableStateOf(false) }
    // Global call configuration, shared by the overview and editor.
    var callSync by rememberSaveable { mutableStateOf(true) }
    var callPattern by rememberSaveable { mutableStateOf("Dolphin") }
    var callReversed by rememberSaveable { mutableStateOf(false) }
    // Global notification configuration, shared by overview and editor.
    var notificationSync by rememberSaveable { mutableStateOf(true) }
    var notificationPattern by rememberSaveable { mutableStateOf("Sharp") }
    var notificationReversed by rememberSaveable { mutableStateOf(false) }
    val notificationEditorStateHolder = rememberSaveableStateHolder()
    val essentialStateHolder = rememberSaveableStateHolder()
    val entryRoute = if (category == AlertCategory.Calls) AlertRoute.Calls else AlertRoute.Notifications
    var routeName by rememberSaveable { mutableStateOf(entryRoute.name) }
    val callEditorStateHolder = rememberSaveableStateHolder()
    // Treat older saved Overview state as the direct destination too.
    val savedRoute = AlertRoute.valueOf(routeName)
    val route = when {
        savedRoute == AlertRoute.Overview -> entryRoute
        category == AlertCategory.Calls -> AlertRoute.Calls
        else -> savedRoute
    }
    val navigateBack: () -> Unit = {
        if (route == AlertRoute.Essential) {
            routeName = AlertRoute.Notifications.name
        } else {
            // No intermediate overview: back goes to the Glyph page.
            onBack()
        }
    }
    BackHandler(onBack = navigateBack)

    if (route == AlertRoute.Calls) {
        callEditorStateHolder.SaveableStateProvider("call-editor") {
            CallAnimationScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                enabled = callEnabled,
                onEnabledChange = { callEnabled = it },
                syncWithRingtone = callSync,
                onSyncChange = { callSync = it },
                selectedPattern = callPattern,
                onPatternChange = { callPattern = it },
                reversed = callReversed,
                onReverseChange = { callReversed = it },
                onBack = navigateBack
            )
        }
        return
    }

    if (route == AlertRoute.Notifications) {
        notificationEditorStateHolder.SaveableStateProvider("notification-editor") {
            NotificationAnimationScreen(
                glyphEnabled = glyphEnabled,
                brightness = brightness,
                enabled = notificationEnabled,
                onEnabledChange = { notificationEnabled = it },
                syncWithNotificationSound = notificationSync,
                onSyncChange = { notificationSync = it },
                selectedPattern = notificationPattern,
                onPatternChange = { notificationPattern = it },
                reversed = notificationReversed,
                onReverseChange = { notificationReversed = it },
                onEssentialNotifications = { routeName = AlertRoute.Essential.name },
                onBack = navigateBack
            )
        }
        return
    }

    if (route == AlertRoute.Essential) {
        essentialStateHolder.SaveableStateProvider("essential-rules") {
            EssentialNotificationsScreen(onBack = navigateBack)
        }
        return
    }

    SettingsPage(
        title = if (category == AlertCategory.Calls) "Calls" else "Notifications",
        onBack = navigateBack
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (category == AlertCategory.Calls) {
                SettingsGroup(title = "Calls") {
                    AlertOverviewRow(
                        title = AlertRoute.Calls.title,
                        summary = "Flash LEDs on incoming calls",
                        iconPath = CALL_ICON,
                        checked = callEnabled,
                        enabled = glyphEnabled,
                        onCheckedChange = { callEnabled = it },
                        onClick = { routeName = AlertRoute.Calls.name }
                    )
                }
            } else {
                SettingsGroup(title = "Notifications") {
                    AlertOverviewRow(
                        title = AlertRoute.Notifications.title,
                        summary = "Flash LEDs on new notifications",
                        iconPath = BELL_ICON,
                        checked = notificationEnabled,
                        enabled = glyphEnabled,
                        onCheckedChange = { notificationEnabled = it },
                        onClick = { routeName = AlertRoute.Notifications.name },
                        index = 0, count = 2
                    )
                    AlertOverviewRow(
                        title = AlertRoute.Essential.title,
                        summary = "Keep Glyph lit until important notifications are read or dismissed",
                        iconPath = ESSENTIAL_ICON,
                        enabled = glyphEnabled,
                        onClick = { routeName = AlertRoute.Essential.name },
                        index = 1, count = 2
                    )
                }
            }
            if (!glyphEnabled) {
                Text("Turn on Glyph lights to use these features.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
private fun AlertOverviewRow(
    title: String,
    summary: String,
    iconPath: String,
    enabled: Boolean,
    onClick: () -> Unit,
    checked: Boolean = false,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    index: Int = 0,
    count: Int = 1
) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.38f
    val icon = remember(iconPath) {
        ImageVector.Builder(
            name = title, defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).addPath(
            pathData = PathParser().parsePathString(iconPath).toNodes(),
            fill = SolidColor(Color.Black)
        ).build()
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = preferenceShape(index, count),
        color = colors.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                    .heightIn(min = 76.dp)
                    .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null,
                    tint = colors.onSurfaceVariant.copy(alpha = alpha),
                    modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface.copy(alpha = alpha))
                    Text(summary, style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant.copy(alpha = alpha))
                }
                SettingsArrow()
            }
            if (onCheckedChange != null) {
                VerticalDivider(modifier = Modifier.height(36.dp), color = colors.outlineVariant)
                Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Switch(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = "Enable $title" },
                        thumbContent = { Text(if (checked) "✓" else "×",
                            style = MaterialTheme.typography.labelLarge) }
                    )
                }
            }
        }
    }
}

private const val CALL_ICON = "M6.62 10.79a15.05 15.05 0 0 0 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1C10.61 21 3 13.39 3 4c0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02z"
private const val BELL_ICON = "M12 22c1.1 0 2-.9 2-2h-4c0 1.1.9 2 2 2z M18 16v-5c0-3.1-1.6-5.6-4.5-6.3V4a1.5 1.5 0 0 0-3 0v.7C7.6 5.4 6 7.9 6 11v5l-2 2v1h16v-1z"
private const val ESSENTIAL_ICON = "M12 22c1.1 0 2-.9 2-2h-4c0 1.1.9 2 2 2zM18 16v-5c0-3.1-1.6-5.6-4.5-6.3V4a1.5 1.5 0 0 0-3 0v.7C7.6 5.4 6 7.9 6 11v5l-2 2v1h16v-1zM20 2a3 3 0 1 0 0 6 3 3 0 1 0 0-6z"
