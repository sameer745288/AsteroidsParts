package dev.sam.asteroidsparts.features.glyph.data

import dev.sam.asteroidsparts.features.glyph.schedule.GlyphSchedule
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import dev.sam.asteroidsparts.features.glyph.volume.VolumeIndicatorStyle

/** Saved user intent, not the current LED state or a service's effective policy. */
internal data class GlyphSettings(
    val enabled: Boolean = true,
    val brightnessLevel: Int = 3,
    val batterySaver: Boolean = false,
    val flipToGlyphEnabled: Boolean = false,
    val flipAnimationEnabled: Boolean = false,
    val flipPattern: String = "Use notification animation (forwards-reverse)",
    val flipRingerMode: FlipRingerMode = FlipRingerMode.FOLLOW_SYSTEM,
    val callEnabled: Boolean = false,
    val callPattern: String = "Dolphin",
    val callReversed: Boolean = false,
    val callSync: Boolean = true,
    val appCalls: Map<String, AppCallRule> = emptyMap(),
    val contactCalls: Map<String, ContactCallRule> = emptyMap(),
    val notificationEnabled: Boolean = false,
    val notificationSync: Boolean = true,
    val notificationReversed: Boolean = false,
    val notificationApps: Map<String, AppNotificationRule> = emptyMap(),
    val notificationChannels: Map<String, Map<String, String>> = emptyMap(),
    val notificationPattern: String = "Sharp",
    val essentialRules: List<EssentialNotificationRule> = emptyList(),
    val essentialTimeout: EssentialNotificationTimeout = EssentialNotificationTimeout.DEFAULT,
    val chargingEnabled: Boolean = false,
    /** Only effective with [chargingEnabled] and while external power is connected. */
    val chargingShakeEnabled: Boolean = true,
    val chargingStrip: GlyphStrip = GlyphStrip.UPPER_LEFT,
    val chargingDirection: GlyphFillDirection = GlyphFillDirection.FORWARD,
    val progressStrip: GlyphStrip = GlyphStrip.RIGHT,
    val progressDirection: GlyphFillDirection = GlyphFillDirection.FORWARD,
    val progressEnabled: Boolean = false,
    val mediaProgressEnabled: Boolean = false,
    val mediaProgressApps: Set<String> = emptySet(),
    val musicVisualizerEnabled: Boolean = false,
    val musicAnimationStyle: MusicAnimationStyle = MusicAnimationStyle.BRIGHTNESS_PULSE,
    val musicVisualizerMode: MusicVisualizationMode = MusicVisualizationMode.BEAT_TRIGGER,
    val volumeIndicatorEnabled: Boolean = false,
    val volumeIndicatorStyle: VolumeIndicatorStyle = VolumeIndicatorStyle.FRACTIONAL_FILL,
    val schedule: GlyphSchedule = GlyphSchedule(),
) {
    init {
        require(brightnessLevel in 1..Phone3aGlyphProfile.BRIGHTNESS_LEVEL_COUNT)
    }

    val brightness: Float
        get() = Phone3aGlyphProfile.driverBrightness(brightnessLevel) /
            Phone3aGlyphProfile.DRIVER_MAX.toFloat()

    companion object {
        fun restoreBrightness(value: Int?): Int =
            value?.takeIf { it in 1..Phone3aGlyphProfile.BRIGHTNESS_LEVEL_COUNT } ?: 3

        fun restoreStrip(value: String?): GlyphStrip =
            GlyphStrip.entries.firstOrNull { it.name == value } ?: GlyphStrip.UPPER_LEFT

        fun restoreProgressStrip(value: String?): GlyphStrip =
            GlyphStrip.entries.firstOrNull { it.name == value } ?: GlyphStrip.RIGHT
    }
}
