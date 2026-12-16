package dev.sam.asteroidsparts.features.glyph.engine

import java.io.InputStream
import java.io.OutputStream

/** Embedded data is optional. Reverse the selected sequence, then cap the
 * foreground preview; never change the saved assignment. */
internal object AlertPreviewPlan {
    const val MAX_SECONDS = 30
    const val MAX_AUDIO_BYTES = 32 * 1024 * 1024

    fun animation(
        sync: Boolean,
        embedded: GlyphAnimation?,
        reverse: Boolean,
        fallback: () -> GlyphAnimation,
    ): GlyphAnimation {
        val source = if (sync && embedded != null) embedded else fallback()
        val count = minOf(source.frameCount, MAX_SECONDS * GlyphAnimation.FPS)
        return GlyphAnimation(List(count) { index ->
            source[if (reverse) source.frameCount - 1 - index else index]
        })
    }

    /** Bound the exact encoded tone snapshot without trusting provider metadata. */
    fun copyTone(input: InputStream, output: OutputStream, checkActive: () -> Unit,
                 maxBytes: Int = MAX_AUDIO_BYTES) {
        require(maxBytes > 0)
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            checkActive()
            val count = input.read(buffer)
            if (count < 0) break
            check(count > 0) { "Audio source made no progress" }
            require(count <= maxBytes - total) { "Tone exceeds preview size limit" }
            output.write(buffer, 0, count)
            total += count
        }
        require(total > 0) { "Tone is empty" }
        checkActive()
    }
}
