package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

/** A live transport session, not a detached write. Clear before relinquishing ownership. */
internal suspend fun holdGlyphFrame(hardware: GlyphHardware, frame: GlyphFrame, level: Int): Unit =
    withContext(Dispatchers.IO) {
        var failure: Throwable? = null
        try {
            hardware.render(frame, level)
            awaitCancellation()
        } catch (error: Throwable) {
            failure = error
            throw error
        } finally {
            withContext(NonCancellable) {
                try { hardware.clear() } catch (cleanup: Throwable) {
                    val original = failure
                    if (original == null) throw cleanup
                    if (original !== cleanup) original.addSuppressed(cleanup)
                }
            }
        }
    }
