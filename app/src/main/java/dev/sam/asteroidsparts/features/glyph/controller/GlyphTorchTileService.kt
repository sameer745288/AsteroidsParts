package dev.sam.asteroidsparts.features.glyph.controller

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

/** Both UI surfaces operate on the same process-local controller request. */
class GlyphTorchTileService : TileService() {
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        val controller = GlyphController.get(this)
        controller.refresh()
        listening = CoroutineScope(Dispatchers.Main.immediate).launch {
            controller.torchState.collect { torch ->
                qsTile?.apply {
                    state = when (torch) {
                        GlyphTorchState.BLOCKED -> Tile.STATE_UNAVAILABLE
                        GlyphTorchState.OFF -> Tile.STATE_INACTIVE
                        GlyphTorchState.ON, GlyphTorchState.PAUSED -> Tile.STATE_ACTIVE
                    }
                    subtitle = torch.description(controller.torchPreviewOnly)
                    updateTile()
                }
            }
        }
    }

    override fun onClick() {
        super.onClick()
        GlyphController.get(this).toggleTorch()
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listening?.cancel()
        super.onDestroy()
    }
}

internal fun GlyphTorchState.description(previewOnly: Boolean): String = when (this) {
    GlyphTorchState.BLOCKED -> "Unavailable"
    GlyphTorchState.OFF -> "Off"
    GlyphTorchState.PAUSED -> "Paused"
    GlyphTorchState.ON -> if (previewOnly) "Preview only" else "On"
}
