package dev.sam.asteroidsparts.features.assist

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.components.MainSwitchPreference
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

// These are UI preview identifiers, not Clover's real action IDs or settings keys.
internal enum class AssistAction(val label: String, val description: String) {
    WALLET("Open Wallet", "Quickly access your wallet"),
    CAMERA("Open Camera", "Quickly open the camera"),
    ASSISTANT("Voice Assistant", "Open your digital assistant"),
    NONE("No action", "Do not launch an action")
}

internal enum class AssistGesture(val label: String, val defaultAction: AssistAction) {
    SINGLE("Single press", AssistAction.WALLET),
    DOUBLE("Double press", AssistAction.CAMERA),
    LONG("Long press", AssistAction.ASSISTANT)
}

private enum class AssistOption(val title: String, val summary: String) {
    SILENCE("Silence incoming calls", "Pressing Assist Key during an incoming call silences the ringer"),
    SHUTTER("Camera shutter button", "Pressing Assist Key inside Camera app snaps a photo or captures video"),
    POCKET("Pocket detection", "Ignore key presses when the proximity sensor is covered"),
    SCREEN_OFF("Allow when screen is off", "Process gestures even while the screen is asleep"),
    HAPTICS("Vibrate on press", "Provide haptic feedback when an action is triggered")
}

// Deliberately app-private. Replace with the verified Clover settings adapter later.
private class AssistPreviewStore(private val prefs: SharedPreferences) {
    val enabled = mutableStateOf(prefs.getBoolean("enabled", true))
    val actions = mutableStateMapOf<AssistGesture, AssistAction>()
    val options = mutableStateMapOf<AssistOption, Boolean>()
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    init { refresh() }

    fun start() { prefs.registerOnSharedPreferenceChangeListener(listener); refresh() }
    fun stop() { prefs.unregisterOnSharedPreferenceChangeListener(listener) }

    private fun refresh() {
        enabled.value = prefs.getBoolean("enabled", true)
        AssistGesture.entries.forEach { gesture ->
            val stored = prefs.getString("action_${gesture.name}", null)
            actions[gesture] = AssistAction.entries.firstOrNull { it.name == stored } ?: gesture.defaultAction
        }
        AssistOption.entries.forEach { option ->
            options[option] = prefs.getBoolean("option_${option.name}", true)
        }
    }

    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean("enabled", value).apply()
        refresh()
    }
    fun setAction(gesture: AssistGesture, action: AssistAction) {
        prefs.edit().putString("action_${gesture.name}", action.name).apply()
        refresh()
    }
    fun setOption(option: AssistOption, value: Boolean) {
        prefs.edit().putBoolean("option_${option.name}", value).apply()
        refresh()
    }
}

@Composable
private fun rememberAssistPreviewStore(): AssistPreviewStore {
    val context = LocalContext.current.applicationContext
    val store = remember(context) {
        AssistPreviewStore(context.getSharedPreferences("assist_ui_preview", Context.MODE_PRIVATE))
    }
    DisposableEffect(store) {
        store.start()
        onDispose { store.stop() }
    }
    return store
}

@Composable
internal fun AssistKeyScreen(onBack: () -> Unit, onGestureClick: (AssistGesture) -> Unit) {
    val store = rememberAssistPreviewStore()
    val enabled = store.enabled.value

    // SettingsPage already uses the shared collapsing Material toolbar, without BackHandler.
    SettingsPage(title = "Assist Key", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AssistKeyDevicePreview(enabled = enabled)
            Text(
                "Customize the Assist Key to quickly access your favorite actions.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            MainSwitchPreference("Use Assist Key", enabled, store::setEnabled)
            SettingsGroup("Gestures & actions") {
                AssistGesture.entries.forEachIndexed { index, gesture ->
                    AssistGestureRow(
                        gesture = gesture,
                        summary = (store.actions[gesture] ?: gesture.defaultAction).label,
                        enabled = enabled, index = index, count = AssistGesture.entries.size,
                        onClick = { onGestureClick(gesture) }
                    )
                }
            }
            AssistOptionsGroup("Context-aware actions", listOf(AssistOption.SILENCE, AssistOption.SHUTTER), store)
            AssistOptionsGroup("Mistouch prevention & display", listOf(AssistOption.POCKET, AssistOption.SCREEN_OFF), store)
            AssistOptionsGroup("Haptics", listOf(AssistOption.HAPTICS), store)
        }
    }
}

@Composable
private fun AssistGestureRow(
    gesture: AssistGesture, summary: String, enabled: Boolean,
    index: Int, count: Int, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.38f
    Row(
        modifier = Modifier.fillMaxWidth().clip(preferenceShape(index, count))
            .background(colors.settingsPreferenceBackground).clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AssistGestureIcon(gesture, enabled)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(gesture.label, style = MaterialTheme.typography.titleMedium, color = colors.onSurface.copy(alpha = alpha))
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant.copy(alpha = alpha))
        }
        SettingsArrow()
    }
}

@Composable
private fun AssistGestureIcon(gesture: AssistGesture, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    // Keep the pastel gesture chips in the same tonal family as the artwork.
    // Light mode keeps its original roles; dark mode uses the light Monet pair.
    val chipColors = if (isSystemInDarkTheme()) dynamicLightColorScheme(context) else colors
    val ink = chipColors.onSecondaryContainer.copy(alpha = if (enabled) 1f else .38f)
    Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
        .background(chipColors.secondaryContainer), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(24.dp)) {
            val r = size.minDimension * .17f
            val stroke = Stroke(width = 2.dp.toPx())
            when (gesture) {
                AssistGesture.SINGLE -> drawCircle(ink, r * 1.3f, style = stroke)
                AssistGesture.DOUBLE -> {
                    drawCircle(ink, r, Offset(size.width * .27f, center.y), style = stroke)
                    drawCircle(ink, r, Offset(size.width * .73f, center.y), style = stroke)
                }
                AssistGesture.LONG -> drawRoundRect(ink, Offset(size.width * .37f, size.height * .14f), Size(size.width * .26f, size.height * .72f), CornerRadius(size.width * .13f))
            }
        }
    }
}

@Composable
private fun AssistOptionsGroup(title: String, options: List<AssistOption>, store: AssistPreviewStore) {
    SettingsGroup(title) {
        options.forEachIndexed { index, option ->
            SwitchPreference(
                title = option.title, summary = option.summary,
                checked = store.options[option] ?: true,
                index = index, count = options.size, enabled = store.enabled.value,
                onCheckedChange = { store.setOption(option, it) }
            )
        }
    }
}

/** One activity window per gesture picker. No custom back callbacks or transitions. */
class AssistGestureActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_GESTURE = "dev.sam.asteroidsparts.ASSIST_GESTURE"
        internal fun intent(context: Context, gesture: AssistGesture) =
            Intent(context, AssistGestureActivity::class.java).putExtra(EXTRA_GESTURE, gesture.name)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val gesture = AssistGesture.entries.firstOrNull { it.name == getIntent().getStringExtra(EXTRA_GESTURE) }
        if (gesture == null) { finish(); return }
        setContent {
            AsteroidsPartsTheme { AssistActionPicker(gesture, onBack = { finish() }) }
        }
    }
}

@Composable
private fun AssistActionPicker(gesture: AssistGesture, onBack: () -> Unit) {
    val store = rememberAssistPreviewStore()
    val action = store.actions[gesture] ?: gesture.defaultAction
    SettingsPage(title = gesture.label, onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AssistKeyDevicePreview(enabled = store.enabled.value, gesture = gesture, action = action)
            Text("Choose what happens when you use this gesture.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsGroup("Actions") {
                    AssistAction.entries.forEachIndexed { index, candidate ->
                        val selected = candidate == action
                        Row(
                            Modifier.fillMaxWidth().clip(preferenceShape(index, AssistAction.entries.size))
                                .background(MaterialTheme.colorScheme.settingsPreferenceBackground)
                                .selectable(selected = selected, enabled = store.enabled.value, role = Role.RadioButton,
                                    onClick = { store.setAction(gesture, candidate) })
                                .heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            RadioButton(selected = selected, onClick = null, enabled = store.enabled.value)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(candidate.label, style = MaterialTheme.typography.titleMedium)
                                Text(candidate.description, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
