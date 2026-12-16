package dev.sam.asteroidsparts.features.glyph.controller

import android.service.quicksettings.TileService
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.data.SavedGlyphTile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Shares the durable Flip preference with its settings page; the existing host owns monitoring. */
class FlipToGlyphTileService : TileService() {
    private val repository by lazy { GlyphSettingsRepository.get(this) }
    private var listening: Job? = null
    private val presenter by lazy {
        GlyphTilePresenter(this, { qsTile }, { R.drawable.ic_flip_to_glyph })
    }

    private fun render() {
        val saved = repository.state.value
        val presentation = flipToGlyphTileState(
            (saved as? GlyphSettingsState.Ready)?.settings,
            GlyphController.get(this).policy.value,
            loading = saved == GlyphSettingsState.Loading,
        )
        presenter.show(presentation.enabled,
            if (SavedGlyphTile.FLIP in repository.pendingTileWrites.value) "Saving…" else presentation.subtitle)
    }

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        presenter.reset()
        val controller = GlyphController.get(this)
        controller.refresh()
        render()
        listening = CoroutineScope(Dispatchers.Main.immediate).launch {
            combine(repository.state, controller.policy, repository.pendingTileWrites) { _, _, _ -> Unit }
                .collect { render() }
        }
    }

    override fun onClick() {
        super.onClick()
        val accepted = repository.toggleTile(SavedGlyphTile.FLIP)
        if (accepted) render()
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
