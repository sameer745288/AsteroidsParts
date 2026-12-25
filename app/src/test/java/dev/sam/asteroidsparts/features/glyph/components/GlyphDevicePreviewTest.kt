package dev.sam.asteroidsparts.features.glyph.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlyphDevicePreviewTest {
    @Test
    fun onlyTheProShowsTheBackOfThePro() {
        assertTrue(isPhone3aPro("A059P"))
        listOf("A059", "A059PX", "a059p", "").forEach { assertFalse(it, isPhone3aPro(it)) }
    }
}
