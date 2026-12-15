package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import java.io.Reader

/** Phone (3a) bundled animation, in driver channel order. */
internal class GlyphAnimation(frames: List<GlyphFrame>) {
    private val frames = frames.toList()
    init { require(this.frames.isNotEmpty()) { "Animation is empty" } }
    val frameCount: Int get() = frames.size
    operator fun get(index: Int): GlyphFrame = frames[index]

    /** Flip and its preview share the 30-second physical session limit. */
    fun forwardReverse(): GlyphAnimation {
        val count = minOf(frameCount, 15 * FPS)
        return GlyphAnimation(List(count * 2) { i -> get(if (i < count) i else count * 2 - 1 - i) })
    }

    companion object {
        const val FPS = 60
        const val MAX_FRAMES = FPS * 60

        /** Accept one optional trailing comma, but reject missing/internal empty channels. */
        fun parseCsv(reader: Reader): GlyphAnimation {
            val frames = mutableListOf<GlyphFrame>()
            reader.buffered().useLines { lines ->
                lines.forEachIndexed { index, raw ->
                    val line = raw.trim().let { if (index == 0) it.removePrefix("\uFEFF") else it }
                    if (line.isNotBlank()) {
                        require(frames.size < MAX_FRAMES) { "Animation exceeds $MAX_FRAMES frames" }
                        val parts = line.removeSuffix(",").split(',')
                        require(parts.size == Phone3aGlyphProfile.CHANNEL_COUNT) {
                            "Line ${index + 1}: expected 36 channels, found ${parts.size}"
                        }
                        val values = IntArray(parts.size) { channel ->
                            val value = parts[channel].trim().toIntOrNull()
                            require(value != null && value in 0..Phone3aGlyphProfile.FRAME_MAX) {
                                "Line ${index + 1}, channel $channel: expected 0..4095"
                            }
                            value
                        }
                        frames += GlyphFrame.of(values)
                    }
                }
            }
            return GlyphAnimation(frames)
        }
    }
}
