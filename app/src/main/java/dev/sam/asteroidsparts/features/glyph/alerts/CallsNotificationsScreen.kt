package dev.sam.asteroidsparts.features.glyph.alerts

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.calls.CallAnimationScreen
import dev.sam.asteroidsparts.features.glyph.navigation.LocalGlyphNavigation
import dev.sam.asteroidsparts.features.glyph.navigation.rememberGlyphState
import dev.sam.asteroidsparts.features.glyph.notifications.EssentialNotificationsScreen
import dev.sam.asteroidsparts.features.glyph.notifications.NotificationAnimationScreen

enum class AlertCategory { Calls, Notifications }

/** Shared prototype call/notification settings, independent of the current Activity. */
@Composable
fun CallsNotificationsScreen(
    glyphEnabled: Boolean,
    brightness: Float,
    category: AlertCategory,
    onBack: () -> Unit
) {
    val navigation = LocalGlyphNavigation.current
    var callEnabled by rememberGlyphState("CallsNotificationsScreen/callEnabled") { mutableStateOf(false) }
    var notificationEnabled by rememberGlyphState("CallsNotificationsScreen/notificationEnabled") { mutableStateOf(false) }
    // Global call configuration, shared by the overview and editor.
    var callSync by rememberGlyphState("CallsNotificationsScreen/callSync") { mutableStateOf(true) }
    var callPattern by rememberGlyphState("CallsNotificationsScreen/callPattern") { mutableStateOf("Dolphin") }
    var callReversed by rememberGlyphState("CallsNotificationsScreen/callReversed") { mutableStateOf(false) }
    // Global notification configuration, shared by overview and editor.
    var notificationSync by rememberGlyphState("CallsNotificationsScreen/notificationSync") { mutableStateOf(true) }
    val context = LocalContext.current
    val repository = remember(context.applicationContext) { GlyphSettingsRepository.get(context) }
    val saved by repository.state.collectAsState()
    val notificationPattern = (saved as? GlyphSettingsState.Ready)?.settings?.notificationPattern ?: "Sharp"
    var notificationReversed by rememberGlyphState("CallsNotificationsScreen/notificationReversed") { mutableStateOf(false) }
    if (category == AlertCategory.Notifications && navigation.has("essential")) {
        EssentialNotificationsScreen(onBack = onBack)
        return
    }

    if (category == AlertCategory.Calls) {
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
            onBack = onBack
        )
    } else {
        NotificationAnimationScreen(
            glyphEnabled = glyphEnabled,
            brightness = brightness,
            enabled = notificationEnabled,
            onEnabledChange = { notificationEnabled = it },
            syncWithNotificationSound = notificationSync,
            onSyncChange = { notificationSync = it },
            selectedPattern = notificationPattern,
            onPatternChange = { value -> repository.submit { it.copy(notificationPattern = value) } },
            reversed = notificationReversed,
            onReverseChange = { notificationReversed = it },
            onEssentialNotifications = { navigation.open("essential") },
            onBack = onBack
        )
    }
}
