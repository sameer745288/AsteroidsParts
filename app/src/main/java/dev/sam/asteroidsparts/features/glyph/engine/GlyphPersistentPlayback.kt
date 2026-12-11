package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentOutput
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext

/** A live transport session, not a detached write. Clear before relinquishing ownership. */
internal suspend fun holdGlyphFrames(hardware: GlyphHardware, frames: Flow<GlyphPersistentOutput>): Unit =
    withContext(Dispatchers.IO) {
        var failure: Throwable? = null
        try {
            frames.collect { output -> hardware.render(output.frame, output.brightness) }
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
