package dev.sam.asteroidsparts.features.glyph.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.sam.asteroidsparts.features.glyph.volume.VolumeIndicatorStyle

/** Missing, future and wrong-typed values preserve the existing fractional behavior. */
internal object VolumeIndicatorPreferences {
    private val styleKey = stringPreferencesKey("volume_indicator_style")

    fun style(prefs: Preferences): VolumeIndicatorStyle {
        val saved = runCatching { prefs[styleKey] }.getOrNull()
        return VolumeIndicatorStyle.entries.firstOrNull { it.name == saved } ?: VolumeIndicatorStyle.FRACTIONAL_FILL
    }

    fun write(prefs: MutablePreferences, style: VolumeIndicatorStyle) { prefs[styleKey] = style.name }
}
