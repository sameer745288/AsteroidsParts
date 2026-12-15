package dev.sam.asteroidsparts.debug

import dev.sam.asteroidsparts.features.glyph.runtime.GlyphEventListener

class GlyphVoipNotificationService : GlyphEventListener() {
    override val hostVolume = true
    override fun supported() = true
}
