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
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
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
    SettingsPage(title = stringResource(R.string.assist_title), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AssistKeyDevicePreview(enabled = enabled)
                if (!LocalContext.current.resources.getBoolean(R.bool.assist_system_actions_available)) {
                    Text(
                        stringResource(R.string.assist_integration),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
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
                SettingsGroup(stringResource(R.string.assist_mistouch_display)) {
                    SwitchPreference(
                        title = stringResource(R.string.assist_pocket_detection),
                        summary = stringResource(R.string.assist_pocket_detection_summary),
                        checked = settings?.pocketDetection ?: true,
                        index = 0, count = 2, enabled = enabled,
                        onCheckedChange = { model.editor.setPocketDetection(it) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.assist_screen_off),
                        summary = stringResource(R.string.assist_screen_off_summary),
                        checked = settings?.screenOffAllowed ?: true,
                        index = 1, count = 2, enabled = enabled,
                        onCheckedChange = { model.editor.setScreenOffAllowed(it) },
                    )
                }
                SettingsGroup(stringResource(R.string.assist_feedback)) {
                    SwitchPreference(
                        title = stringResource(R.string.assist_haptics),
                        summary = stringResource(R.string.assist_haptics_summary),
                        checked = settings?.hapticFeedback ?: true,
                        enabled = enabled,
                        onCheckedChange = { model.editor.setHapticFeedback(it) },
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** Opens a gesture's picker, or chooses between gestures when [selected] is set. */
@Composable
internal fun AssistGestureRow(
    gesture: AssistGesture, summary: String, enabled: Boolean,
    index: Int, count: Int, selected: Boolean? = null, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.38f
    val chosen = selected == true
    val action = if (selected == null) Modifier.clickable(enabled = enabled, onClick = onClick)
        else Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    Row(
        modifier = Modifier.fillMaxWidth().clip(preferenceShape(index, count))
            .background(if (chosen) colors.secondaryContainer else colors.settingsPreferenceBackground).then(action)
            .heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AssistGestureIcon(gesture, enabled, raised = chosen)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(gesture.label, style = MaterialTheme.typography.titleMedium,
                color = (if (chosen) colors.onSecondaryContainer else colors.onSurface).copy(alpha = alpha))
            Text(summary, style = MaterialTheme.typography.bodyMedium,
                color = (if (chosen) colors.onSecondaryContainer else colors.onSurfaceVariant).copy(alpha = alpha))
        }
        if (chosen) {
            Icon(painterResource(R.drawable.ic_intro_check), contentDescription = null,
                tint = colors.onSecondaryContainer, modifier = Modifier.size(24.dp))
        } else SettingsArrow()
    }
}

@Composable
private fun AssistGestureIcon(gesture: AssistGesture, enabled: Boolean, raised: Boolean) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    // Keep the pastel gesture chips in the same tonal family as the artwork.
    // Light mode keeps its original roles; dark mode uses the light Monet pair.
    val chipColors = if (isSystemInDarkTheme()) {
        remember(context, colors) { dynamicLightColorScheme(context) }
    } else colors
    val ink = chipColors.onSecondaryContainer.copy(alpha = if (enabled) 1f else .38f)
    Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
        // A selected row already has the chip's color in light mode.
        .background(if (raised) chipColors.surfaceBright else chipColors.secondaryContainer), contentAlignment = Alignment.Center) {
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
