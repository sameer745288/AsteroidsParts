package dev.sam.asteroidsparts.features.glyph.data

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class SavedGlyphTileWritesTest {
    @Test fun repeatedTapIsIgnoredUntilWriteCompletes() {
        val writes = SavedGlyphTileWrites()
        assertTrue(writes.tryBegin(SavedGlyphTile.MASTER))
        assertFalse(writes.tryBegin(SavedGlyphTile.MASTER))
        assertEquals(setOf(SavedGlyphTile.MASTER), writes.state.value)
        writes.finish(SavedGlyphTile.MASTER)
        assertTrue(writes.tryBegin(SavedGlyphTile.MASTER))
    }

    @Test fun tilesRemainIndependentAndFailureCanReleaseGate() {
        val writes = SavedGlyphTileWrites()
        assertTrue(writes.tryBegin(SavedGlyphTile.MASTER))
        assertTrue(writes.tryBegin(SavedGlyphTile.FLIP))
        assertEquals(SavedGlyphTile.entries.toSet(), writes.state.value)
        writes.finish(SavedGlyphTile.FLIP)
        assertEquals(setOf(SavedGlyphTile.MASTER), writes.state.value)
        assertTrue(writes.tryBegin(SavedGlyphTile.FLIP))
        writes.finish(SavedGlyphTile.MASTER)
        writes.finish(SavedGlyphTile.FLIP)
        assertEquals(emptySet<SavedGlyphTile>(), writes.state.value)
    }
}
