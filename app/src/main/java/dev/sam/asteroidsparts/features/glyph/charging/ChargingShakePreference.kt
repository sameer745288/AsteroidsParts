package dev.sam.asteroidsparts.features.glyph.charging

import androidx.compose.runtime.Composable
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.ui.components.SwitchPreference

@Composable
internal fun ChargingShakePreference(settings: GlyphSettings, repository: GlyphSettingsRepository) {
    SwitchPreference(
        title = "Shake to show battery level",
        summary = "Shake the phone while it is charging",
        checked = settings.chargingShakeEnabled,
        enabled = settings.enabled && settings.chargingEnabled,
        index = 3, count = 4,
        onCheckedChange = { value -> repository.submit { it.copy(chargingShakeEnabled = value) } },
    )
}
