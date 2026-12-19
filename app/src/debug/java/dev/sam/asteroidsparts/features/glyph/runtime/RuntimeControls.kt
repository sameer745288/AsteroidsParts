package dev.sam.asteroidsparts.features.glyph.runtime

import androidx.compose.runtime.Composable
import dev.sam.asteroidsparts.features.glyph.audio.MusicVisualizerControl
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository

@Composable
internal fun RuntimePermissionsAction() = Unit

@Composable
internal fun RuntimeStatus() = Unit

/** This build has no capture service, so the switch only saves the choice. */
@Composable
internal fun rememberMusicVisualizerControl(
    settings: GlyphSettings, repository: GlyphSettingsRepository,
) = MusicVisualizerControl(settings.musicVisualizerEnabled) { value ->
    repository.submit { it.copy(musicVisualizerEnabled = value) }
}
