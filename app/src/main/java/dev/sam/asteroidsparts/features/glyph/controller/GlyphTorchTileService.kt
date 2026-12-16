package dev.sam.asteroidsparts.features.glyph.controller

import android.service.quicksettings.TileService
import dev.sam.asteroidsparts.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

/** Both UI surfaces operate on the same process-local controller request. */
class GlyphTorchTileService : TileService() {
    private var listening: Job? = null
    private val presenter by lazy {
        GlyphTilePresenter(this, { qsTile }, { enabled ->
            if (enabled == true) R.drawable.ic_glyph_torch else R.drawable.ic_glyph_torch_off
        })
    }

    private fun render(controller: GlyphController) {
        val torch = controller.currentTorchState()
        presenter.show(if (torch == GlyphTorchState.BLOCKED) null else torch.requested,
            torch.description(controller.torchPreviewOnly))
    }

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        presenter.reset()
        val controller = GlyphController.get(this)
        controller.refresh()
        render(controller)
        listening = CoroutineScope(Dispatchers.Main.immediate).launch {
            controller.torchState.collect { render(controller) }
        }
    }

    override fun onClick() {
        super.onClick()
        val controller = GlyphController.get(this)
        controller.toggleTorchFromTile()
        render(controller)
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        presenter.reset()
        super.onStopListening()
    }

    override fun onDestroy() {
        listening?.cancel()
        presenter.reset()
        super.onDestroy()
    }
}

internal fun GlyphTorchState.description(previewOnly: Boolean): String = when (this) {
    GlyphTorchState.BLOCKED -> "Unavailable"
    GlyphTorchState.OFF -> "Off"
    GlyphTorchState.PAUSED -> "Paused"
    GlyphTorchState.ON -> if (previewOnly) "Preview only" else "On"
}
