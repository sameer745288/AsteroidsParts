package dev.sam.asteroidsparts.features.glyph.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode

/** Shared codec, also exercised with a real file-backed DataStore in JVM tests. */
internal object MusicVisualizationPreferences {
    private val enabledKey = booleanPreferencesKey("music_visualizer_enabled")
    private val styleKey = stringPreferencesKey("music_visualizer_animation_style")
    private val modeKey = stringPreferencesKey("music_visualizer_mode")

    fun enabled(prefs: Preferences): Boolean =
        runCatching { prefs[enabledKey] ?: false }.getOrDefault(false)

    fun mode(prefs: Preferences): MusicVisualizationMode {
        val saved = runCatching { prefs[modeKey] ?: "" }.getOrDefault("")
        return MusicVisualizationMode.entries.firstOrNull { it.name == saved }
            ?: MusicVisualizationMode.BEAT_TRIGGER
    }

    fun style(prefs: Preferences): MusicAnimationStyle {
        val saved = runCatching { prefs[styleKey] ?: "" }.getOrDefault("")
        return MusicAnimationStyle.entries.firstOrNull { it.name == saved } ?: MusicAnimationStyle.BRIGHTNESS_PULSE
    }

    fun write(prefs: MutablePreferences, enabled: Boolean, mode: MusicVisualizationMode,
        style: MusicAnimationStyle) {
        prefs[enabledKey] = enabled
        prefs[modeKey] = mode.name
        prefs[styleKey] = style.name
    }
}
