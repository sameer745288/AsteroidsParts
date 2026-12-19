package dev.sam.asteroidsparts.features.actions

/** A single assignment shared by input features. Availability is resolved at execution time. */
internal sealed interface ActionSpec {
    data object None : ActionSpec
    data class Function(val function: BuiltInFunction) : ActionSpec
    data class LaunchApp(val component: LauncherComponent) : ActionSpec
}

/** These IDs can be persisted independently of enum names, order and translated labels. */
internal enum class BuiltInFunction(val persistentId: String) {
    OPEN_WALLET("open_wallet"),
    OPEN_CAMERA("open_camera"),
    REAR_FLASHLIGHT("rear_flashlight"),
    GLYPH_TORCH("glyph_torch"),
    MEDIA_PLAY_PAUSE("media_play_pause"),
    MEDIA_NEXT("media_next"),
    MEDIA_PREVIOUS("media_previous"),
    RINGER_NORMAL("ringer_normal"),
    RINGER_VIBRATE("ringer_vibrate"),
    RINGER_SILENT("ringer_silent"),
    RINGER_CYCLE("ringer_cycle"),
    SCREENSHOT("screenshot"),
    DIGITAL_ASSISTANT("digital_assistant"),
    HOME("home"),
    BACK("back"),
    RECENTS("recents"),
    NOTIFICATION_SHADE("notification_shade"),
}

/** An explicit launcher activity or alias. The settings owner supplies the current user. */
internal data class LauncherComponent(val packageName: String, val className: String) {
    init {
        require(packageName.isNotEmpty() && packageName.none { it.isWhitespace() || it == '/' })
        require(className.isNotEmpty() && className.none { it.isWhitespace() || it == '/' })
        require(!className.startsWith('.')) { "Use the resolved component's full class name" }
    }
}
