package dev.sam.asteroidsparts.features.assist

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.actions.ActionCommand
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.actions.apps.LauncherApp
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalogState
import dev.sam.asteroidsparts.features.actions.command

internal enum class AssistPickerTab(@get:StringRes val label: Int) {
    Functions(R.string.assist_functions),
    Apps(R.string.assist_apps),
}

internal fun assistPickerTab(action: ActionSpec, chosen: AssistPickerTab?): AssistPickerTab =
    chosen ?: if (action is ActionSpec.LaunchApp) AssistPickerTab.Apps else AssistPickerTab.Functions

internal enum class AssistCategory(@get:StringRes val title: Int) {
    General(R.string.assist_general),
    Media(R.string.assist_media),
    Sound(R.string.assist_sound),
    System(R.string.assist_system),
}

internal data class AssistFunctionDisplay(
    @get:StringRes val label: Int,
    @get:DrawableRes val icon: Int,
    val category: AssistCategory,
    @get:StringRes val description: Int? = null,
)

internal val noAssistAction = AssistFunctionDisplay(
    R.string.assist_none, R.drawable.ic_assist_block, AssistCategory.General,
)

internal fun BuiltInFunction.display(): AssistFunctionDisplay = when (this) {
    BuiltInFunction.OPEN_WALLET -> AssistFunctionDisplay(R.string.assist_wallet, R.drawable.ic_assist_account_balance_wallet, AssistCategory.General)
    BuiltInFunction.OPEN_CAMERA -> AssistFunctionDisplay(R.string.assist_camera, R.drawable.ic_assist_photo_camera, AssistCategory.General)
    BuiltInFunction.REAR_FLASHLIGHT -> AssistFunctionDisplay(R.string.assist_flashlight, R.drawable.ic_assist_flashlight_on, AssistCategory.General)
    BuiltInFunction.GLYPH_TORCH -> AssistFunctionDisplay(R.string.assist_glyph_torch, R.drawable.ic_glyph_torch, AssistCategory.General)
    BuiltInFunction.MEDIA_PLAY_PAUSE -> AssistFunctionDisplay(R.string.assist_play_pause, R.drawable.ic_assist_play_pause, AssistCategory.Media)
    BuiltInFunction.MEDIA_NEXT -> AssistFunctionDisplay(R.string.assist_next, R.drawable.ic_assist_skip_next, AssistCategory.Media)
    BuiltInFunction.MEDIA_PREVIOUS -> AssistFunctionDisplay(R.string.assist_previous, R.drawable.ic_assist_skip_previous, AssistCategory.Media)
    BuiltInFunction.RINGER_NORMAL -> AssistFunctionDisplay(R.string.assist_ring, R.drawable.ic_assist_notifications, AssistCategory.Sound)
    BuiltInFunction.RINGER_VIBRATE -> AssistFunctionDisplay(R.string.assist_vibrate, R.drawable.ic_assist_vibration, AssistCategory.Sound)
    BuiltInFunction.RINGER_SILENT -> AssistFunctionDisplay(R.string.assist_silent, R.drawable.ic_assist_notifications_off, AssistCategory.Sound)
    BuiltInFunction.RINGER_CYCLE -> AssistFunctionDisplay(
        R.string.assist_cycle_sound, R.drawable.ic_assist_cycle, AssistCategory.Sound, R.string.assist_cycle_sound_summary,
    )
    BuiltInFunction.SCREENSHOT -> AssistFunctionDisplay(R.string.assist_screenshot, R.drawable.ic_assist_screenshot, AssistCategory.System)
    BuiltInFunction.DIGITAL_ASSISTANT -> AssistFunctionDisplay(R.string.assist_assistant, R.drawable.ic_assist_keyboard_voice, AssistCategory.System)
    BuiltInFunction.HOME -> AssistFunctionDisplay(R.string.assist_home, R.drawable.ic_assist_home, AssistCategory.System)
    BuiltInFunction.BACK -> AssistFunctionDisplay(R.string.assist_back, R.drawable.ic_assist_arrow_back, AssistCategory.System)
    BuiltInFunction.RECENTS -> AssistFunctionDisplay(R.string.assist_recents, R.drawable.ic_assist_view_agenda, AssistCategory.System)
    BuiltInFunction.NOTIFICATION_SHADE -> AssistFunctionDisplay(R.string.assist_notification_shade, R.drawable.ic_assist_top_panel_open, AssistCategory.System)
}

/** What this build can run. Saved assignments stay visible either way. */
internal fun ActionSpec.isAvailable(systemActions: Boolean, foregroundLaunch: Boolean): Boolean =
    when ((this as? ActionSpec.Function)?.function?.command()) {
        is ActionCommand.System -> systemActions
        ActionCommand.OpenCamera -> systemActions || foregroundLaunch
        else -> true
    }

internal val assistFunctions = (listOf(ActionSpec.None to noAssistAction) +
    BuiltInFunction.entries.map { ActionSpec.Function(it) to it.display() })
    .groupBy { it.second.category }

/** The same groups without anything this build can't run. */
internal fun availableAssistFunctions(systemActions: Boolean, foregroundLaunch: Boolean) =
    assistFunctions.mapValues { (_, choices) ->
        choices.filter { (action, _) -> action.isAvailable(systemActions, foregroundLaunch) }
    }.filterValues { it.isNotEmpty() }

internal val LauncherApp.displayName: String
    get() = launcherLabel?.let { "$appLabel · $it" } ?: appLabel

internal inline fun ActionSpec.LaunchApp.appLabel(
    catalog: LauncherAppCatalogState,
    unavailable: (String) -> String,
): String = when (catalog) {
    is LauncherAppCatalogState.Ready -> catalog.snapshot.find(component)?.displayName
        ?: unavailable(component.packageName)
    else -> component.packageName
}

@Composable
internal fun ActionSpec.summary(catalog: LauncherAppCatalogState): String = when (this) {
    ActionSpec.None -> stringResource(noAssistAction.label)
    is ActionSpec.Function -> stringResource(function.display().label)
    is ActionSpec.LaunchApp -> appLabel(catalog) { stringResource(R.string.assist_app_unavailable, it) }
}
