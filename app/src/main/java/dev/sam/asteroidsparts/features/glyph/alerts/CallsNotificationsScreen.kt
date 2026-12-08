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
    var notificationEnabled by rememberGlyphState("CallsNotificationsScreen/notificationEnabled") { mutableStateOf(false) }
    // Global call configuration, shared by the overview and editor.
    // Global notification configuration, shared by overview and editor.
    var notificationSync by rememberGlyphState("CallsNotificationsScreen/notificationSync") { mutableStateOf(true) }
    val context = LocalContext.current
    val repository = remember(context.applicationContext) { GlyphSettingsRepository.get(context) }
    val saved by repository.state.collectAsState()
    val callSettings = (saved as? GlyphSettingsState.Ready)?.settings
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
            enabled = callSettings?.callEnabled ?: false,
            onEnabledChange = { value -> repository.submit { it.copy(callEnabled = value) } },
            syncWithRingtone = callSettings?.callSync ?: true,
            onSyncChange = { value -> repository.submit { it.copy(callSync = value) } },
            selectedPattern = callSettings?.callPattern ?: "Dolphin",
            onPatternChange = { value -> repository.submit { it.copy(callPattern = value) } },
            reversed = callSettings?.callReversed ?: false,
            onReverseChange = { value -> repository.submit { it.copy(callReversed = value) } },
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
