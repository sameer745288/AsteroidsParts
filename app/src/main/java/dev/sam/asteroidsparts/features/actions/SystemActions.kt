package dev.sam.asteroidsparts.features.actions

/** Actions an ordinary app cannot run from the background. */
internal enum class SystemAction { WALLET, ASSISTANT, SCREENSHOT, HOME, BACK, RECENTS, NOTIFICATIONS }

/**
 * The ROM's typed route for a physical key press. The system checks every request again and
 * accepts one per key release, so a caller must not retry.
 */
internal interface SystemActions {
    val ringer: RingerControl

    fun launch(component: LauncherComponent): ActionResult
    fun openCamera(): ActionResult
    fun perform(action: SystemAction): ActionResult
}
