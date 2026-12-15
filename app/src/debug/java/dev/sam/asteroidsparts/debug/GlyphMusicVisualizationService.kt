package dev.sam.asteroidsparts.debug

import dev.sam.asteroidsparts.features.glyph.runtime.LiveMusicService

class GlyphMusicVisualizationService : LiveMusicService() {
    override val diagnostics = true
    override val openActivity = GlyphDiagnosticsActivity::class.java
    override fun supported() = true

    companion object {
        const val ACTION_START = LiveMusicService.ACTION_START
        internal val state = LiveMusicService.state
    }
}
