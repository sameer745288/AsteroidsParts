package dev.sam.asteroidsparts.features.glyph.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal enum class SavedGlyphTile { MASTER, FLIP }

/** Independent, process-scoped in-flight gates for the durable QS preferences. */
internal class SavedGlyphTileWrites {
    private val pending = MutableStateFlow<Set<SavedGlyphTile>>(emptySet())
    val state: StateFlow<Set<SavedGlyphTile>> = pending

    fun tryBegin(tile: SavedGlyphTile): Boolean {
        while (true) {
            val before = pending.value
            if (tile in before) return false
            if (pending.compareAndSet(before, before + tile)) return true
        }
    }

    fun finish(tile: SavedGlyphTile) {
        while (true) {
            val before = pending.value
            if (tile !in before || pending.compareAndSet(before, before - tile)) return
        }
    }
}
