package dev.sam.asteroidsparts.features.glyph.hardware

import java.io.IOException

/** One remote lease per playback. The IPC contract carries unscaled logical frames. */
internal interface GlyphLease {
    fun acquire(): Boolean
    fun frame(channels: IntArray, level: Int): Boolean
    fun release(): Boolean
}

internal class RemoteGlyphHardware(
    private val lease: GlyphLease,
    private val eligible: (Int) -> Boolean,
) : GlyphHardware {
    private var attempted = false
    private var closed = false
    private var failed = false

    @Volatile var cleanupUnconfirmed = false
        private set

    override fun render(frame: GlyphFrame, brightnessLevel: Int) {
        renderIfCurrent(frame, brightnessLevel) { true }
    }

    @Synchronized
    override fun renderIfCurrent(frame: GlyphFrame, brightnessLevel: Int, current: () -> Boolean): Boolean {
        require(brightnessLevel in 1..Phone3aGlyphProfile.BRIGHTNESS_LEVEL_COUNT)
        if (closed || failed || !eligible(brightnessLevel)) throw IOException("Glyph session unavailable")
        failed = true
        if (!attempted) {
            attempted = true // A transaction may have succeeded even if the response was lost.
            if (!lease.acquire()) {
                attempted = false
                throw IOException("Glyph lease refused")
            }
        }
        if (!current()) {
            failed = false
            return false
        }
        if (!eligible(brightnessLevel) || !lease.frame(frame.copyChannels(), brightnessLevel)) {
            throw IOException("Glyph frame rejected")
        }
        failed = false
        return true
    }

    @Synchronized
    override fun clear() {
        if (closed) return
        closed = true
        if (attempted) {
            cleanupUnconfirmed = true
            if (!lease.release()) throw IOException("Glyph cleanup unconfirmed")
            cleanupUnconfirmed = false
        }
    }
}
