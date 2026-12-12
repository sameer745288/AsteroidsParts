package dev.sam.asteroidsparts.features.glyph.hardware

/** Immutable full frame in driver channel order, with 12-bit pattern intensities. */
internal class GlyphFrame private constructor(private val channels: IntArray) {
    companion object {
        fun of(values: IntArray): GlyphFrame {
            val snapshot = values.copyOf()
            require(snapshot.size == Phone3aGlyphProfile.CHANNEL_COUNT) {
                "Expected ${Phone3aGlyphProfile.CHANNEL_COUNT} channels"
            }
            require(snapshot.all { it in 0..Phone3aGlyphProfile.FRAME_MAX }) {
                "Frame intensities must be 0..${Phone3aGlyphProfile.FRAME_MAX}"
            }
            return GlyphFrame(snapshot)
        }

        fun uniform(intensity: Int): GlyphFrame =
            of(IntArray(Phone3aGlyphProfile.CHANNEL_COUNT) { intensity })

        val Off = uniform(0)
    }

    fun isOff(): Boolean = channels.all { it == 0 }

    fun sameChannels(other: GlyphFrame): Boolean = this === other || channels.contentEquals(other.channels)

    /** A transport receives its own snapshot, never the backing array. */
    fun copyChannels(): IntArray = channels.copyOf()

    /** Integer scaling matches the reference Phone (3a) full-frame driver contract. */
    fun toDriverPayload(brightnessLevel: Int): String {
        val ceiling = Phone3aGlyphProfile.driverBrightness(brightnessLevel)
        return channels.joinToString(" ") { (it * ceiling / Phone3aGlyphProfile.FRAME_MAX).toString() }
    }
}
