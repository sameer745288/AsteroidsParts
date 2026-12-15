package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

internal fun toggleMaster(settings: GlyphSettings) =
    settings.copy(enabled = !settings.enabled)

internal fun tileSubtitle(state: GlyphSettingsState, policy: GlyphRuntimePolicy): String = when (state) {
    GlyphSettingsState.Loading -> "Loading…"
    GlyphSettingsState.Unavailable -> "Unavailable"
    is GlyphSettingsState.Ready -> when {
        !state.settings.enabled -> "Off"
        policy == GlyphRuntimePolicy.Blocked.SCHEDULE -> "Paused by schedule"
        policy == GlyphRuntimePolicy.Blocked.POWER_SAVE -> "Battery Saver"
        policy is GlyphRuntimePolicy.Allowed -> "On"
        else -> "Updating…"
    }
}

class GlyphTileService : TileService() {
    private val repository by lazy { GlyphSettingsRepository.get(this) }
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        val controller = GlyphController.get(this)
        controller.refresh()
        listening = CoroutineScope(Dispatchers.Main.immediate).launch {
            combine(repository.state, controller.policy) { saved, policy ->
                (saved as? GlyphSettingsState.Ready)?.settings?.enabled to tileSubtitle(saved, policy)
            }.collect { (enabled, detail) ->
                qsTile?.apply {
                    state = when (enabled) {
                        true -> Tile.STATE_ACTIVE
                        false -> Tile.STATE_INACTIVE
                        null -> Tile.STATE_UNAVAILABLE
                    }
                    subtitle = detail
                    updateTile()
                }
            }
        }
    }

    override fun onClick() {
        super.onClick()
        if (repository.state.value is GlyphSettingsState.Ready) {
            repository.submit(::toggleMaster)
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        super.onStopListening()
    }

    override fun onDestroy() {
        listening?.cancel()
        super.onDestroy()
    }
}
