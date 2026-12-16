package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.data.SavedGlyphTile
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
    private var last: Pair<Boolean?, String>? = null

    private fun render() {
        val saved = repository.state.value
        val enabled = (saved as? GlyphSettingsState.Ready)?.settings?.enabled
        val detail = if (SavedGlyphTile.MASTER in repository.pendingTileWrites.value) "Saving…"
            else tileSubtitle(saved, GlyphController.get(this).policy.value)
        val next = enabled to detail
        if (last == next) return
        qsTile?.apply {
            state = when (enabled) {
                true -> Tile.STATE_ACTIVE
                false -> Tile.STATE_INACTIVE
                null -> Tile.STATE_UNAVAILABLE
            }
            subtitle = detail
            updateTile()
            last = next
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        val controller = GlyphController.get(this)
        controller.refresh()
        last = null
        render()
        listening = CoroutineScope(Dispatchers.Main.immediate).launch {
            combine(repository.state, controller.policy, repository.pendingTileWrites) { _, _, _ -> Unit }
                .collect { render() }
        }
    }

    override fun onClick() {
        super.onClick()
        val accepted = repository.toggleTile(SavedGlyphTile.MASTER)
        if (accepted) render()
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        last = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listening?.cancel()
        super.onDestroy()
    }
}
