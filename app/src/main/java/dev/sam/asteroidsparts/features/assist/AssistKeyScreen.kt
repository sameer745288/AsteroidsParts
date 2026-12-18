package dev.sam.asteroidsparts.features.assist

import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalogState
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.features.assist.gesture.AssistPressGesture
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.components.MainSwitchPreference
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.SwitchPreference
import dev.sam.asteroidsparts.ui.components.preferenceShape

internal enum class AssistGesture(private val title: Int, val press: AssistPressGesture) {
    SINGLE(R.string.assist_single, AssistPressGesture.SINGLE),
    DOUBLE(R.string.assist_double, AssistPressGesture.DOUBLE),
    LONG(R.string.assist_long, AssistPressGesture.LONG);

    val label: String @Composable get() = stringResource(title)
}

/** Pocket and screen-off are saved settings. The others remain previews without a backend. */
private enum class AssistOption(val title: String, val summary: String) {
    SILENCE("Silence incoming calls", "Pressing Assist Key during an incoming call silences the ringer"),
    SHUTTER("Camera shutter button", "Pressing Assist Key inside Camera app snaps a photo or captures video"),
    POCKET("Pocket detection", "Ignore key presses when the proximity sensor is covered"),
    SCREEN_OFF("Allow when screen is off", "Use flashlight, Glyph Torch and media controls while the screen is off"),
    HAPTICS("Vibrate on press", "Provide haptic feedback when an action is triggered")
}

@Composable
internal fun AssistKeyScreen(
    model: AssistSettingsModel,
    onBack: () -> Unit,
    onGestureClick: (AssistGesture) -> Unit,
) {
    val state by model.settings.collectAsStateWithLifecycle()
    val snackbar = rememberAssistSnackbar(model.editor)
    val settings = (state as? AssistSettingsState.Ready)?.settings
    val enabled = settings?.enabled == true
    val hasAppAssignment = settings?.let { saved ->
        AssistPressGesture.entries.any { saved.assignment(it) is ActionSpec.LaunchApp }
    } ?: false
    val catalog = if (hasAppAssignment) {
        model.launcherApps.state.collectAsStateWithLifecycle().value
    } else LauncherAppCatalogState.Loading
    val (previews, setPreview) = rememberAssistPreviewOptions()
    val options = previews + mapOf(
        AssistOption.POCKET to (settings?.pocketDetection ?: true),
        AssistOption.SCREEN_OFF to (settings?.screenOffAllowed ?: true),
    )
    val setOption: (AssistOption, Boolean) -> Unit = { option, value ->
        when (option) {
            AssistOption.POCKET -> model.editor.setPocketDetection(value)
            AssistOption.SCREEN_OFF -> model.editor.setScreenOffAllowed(value)
            else -> setPreview(option, value)
        }
    }

    SettingsPage(title = stringResource(R.string.assist_title), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AssistKeyDevicePreview(enabled = enabled)
                Text(
                    stringResource(R.string.assist_integration),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                MainSwitchPreference(
                    title = stringResource(R.string.assist_master),
                    checked = enabled,
                    onCheckedChange = { if (settings != null) model.editor.toggleMaster(settings) },
                    enabled = settings != null,
                )
                if (state == AssistSettingsState.Unavailable) AssistSettingsStatus(state)
                SettingsGroup(stringResource(R.string.assist_gestures)) {
                    AssistGesture.entries.forEachIndexed { index, gesture ->
                        AssistGestureRow(
                            gesture = gesture,
                            summary = settings?.assignment(gesture.press)?.summary(catalog)
                                ?: stringResource(if (state == AssistSettingsState.Loading) R.string.assist_loading else R.string.assist_unavailable),
                            enabled = enabled,
                            index = index, count = AssistGesture.entries.size,
                            onClick = { onGestureClick(gesture) }
                        )
                    }
                }
                AssistOptionsGroup("Context-aware actions", listOf(AssistOption.SILENCE, AssistOption.SHUTTER), options, enabled, setOption)
                AssistOptionsGroup("Mistouch prevention & display", listOf(AssistOption.POCKET, AssistOption.SCREEN_OFF), options, enabled, setOption)
                AssistOptionsGroup("Haptics", listOf(AssistOption.HAPTICS), options, enabled, setOption)
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun rememberAssistPreviewOptions(): Pair<Map<AssistOption, Boolean>, (AssistOption, Boolean) -> Unit> {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("assist_ui_preview", Context.MODE_PRIVATE) }
    val options = remember(prefs) { mutableStateMapOf<AssistOption, Boolean>() }
    LifecycleStartEffect(prefs) {
        fun refresh() {
            AssistOption.entries.forEach { option ->
                options[option] = prefs.getBoolean("option_${option.name}", true)
            }
        }
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key.startsWith("option_")) refresh()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        refresh()
        onStopOrDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return options to { option, value -> prefs.edit().putBoolean("option_${option.name}", value).apply() }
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
    val chipColors = if (isSystemInDarkTheme()) {
        remember(context, colors) { dynamicLightColorScheme(context) }
    } else colors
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
private fun AssistOptionsGroup(
    title: String,
    options: List<AssistOption>,
    values: Map<AssistOption, Boolean>,
    enabled: Boolean,
    setOption: (AssistOption, Boolean) -> Unit,
) {
    SettingsGroup(title) {
        options.forEachIndexed { index, option ->
            SwitchPreference(
                title = option.title, summary = option.summary,
                checked = values[option] ?: true,
                index = index, count = options.size, enabled = enabled,
                onCheckedChange = { setOption(option, it) }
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
        val model = ViewModelProvider(this)[AssistSettingsModel::class.java]
        setContent {
            AsteroidsPartsTheme { AssistActionPicker(gesture, model, onBack = { finish() }) }
        }
    }
}
