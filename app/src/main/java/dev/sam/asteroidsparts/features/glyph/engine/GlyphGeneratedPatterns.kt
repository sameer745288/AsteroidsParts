package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import dev.sam.asteroidsparts.features.glyph.volume.VolumeIndicatorStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Phone (3a) physical channel groups, corrected from device observations and driver reference. */
internal enum class GlyphStrip(val label: String, val channels: IntRange) {
    UPPER_LEFT("Upper-left", 0..19),
    RIGHT("Right", 20..30),
    LOWER_LEFT("Lower-left", 31..35);

    fun fraction(frame: GlyphFrame): Float {
        val values = frame.copyChannels()
        return channels.sumOf { values[it] }.toFloat() /
            (channels.count() * Phone3aGlyphProfile.FRAME_MAX)
    }
}

/** Spatial fill order, independent of playback time and physical strip geometry. */
internal enum class GlyphFillDirection(val label: String) {
    FORWARD("Forward"), REVERSE("Reverse");

    companion object {
        fun restore(value: String?): GlyphFillDirection =
            entries.firstOrNull { it.name == value } ?: FORWARD
    }
}

/** Pure frame generators. No Android, service, timing or hardware dependencies. */
internal object GlyphGeneratedPatterns {
    fun level(
        strip: GlyphStrip,
        fraction: Float,
        direction: GlyphFillDirection = GlyphFillDirection.FORWARD,
    ): GlyphFrame {
        val values = IntArray(Phone3aGlyphProfile.CHANNEL_COUNT)
        writeLevel(values, strip, fraction, direction)
        return GlyphFrame.of(values)
    }

    /** Write one strip into reusable full-frame storage without touching other strips.
     * Default coverage matches level's established linear edge. Audio can ease just
     * the fractional boundary LED, keeping all covered LEDs at the same raw intensity.
     */
    fun writeLevel(
        values: IntArray,
        strip: GlyphStrip,
        fraction: Float,
        direction: GlyphFillDirection = GlyphFillDirection.FORWARD,
        softEdge: Boolean = false,
    ) {
        require(values.size == Phone3aGlyphProfile.CHANNEL_COUNT)
        require(fraction.isFinite() && fraction in 0f..1f)
        val count = strip.channels.count()
        val amount = fraction * count
        for (index in 0 until count) {
            val coverage = (amount - index).coerceIn(0f, 1f)
            val edge = if (softEdge) coverage * coverage * (3f - 2f * coverage) else coverage
            val channel = if (direction == GlyphFillDirection.FORWARD) strip.channels.first + index
                else strip.channels.last - index
            values[channel] = (edge * Phone3aGlyphProfile.FRAME_MAX).roundToInt()
        }
    }

    /** Spatial progress uses whole LEDs at uniform intensity. The nearest channel count
     * minimizes error in represented length, rather than encoding a fractional LED as dim light.
     */
    fun indicatorLevel(
        strip: GlyphStrip,
        fraction: Float,
        direction: GlyphFillDirection = GlyphFillDirection.FORWARD,
    ): GlyphFrame {
        require(fraction.isFinite() && fraction in 0f..1f)
        val count = (fraction * strip.channels.count()).roundToInt()
        val channels = if (direction == GlyphFillDirection.FORWARD) strip.channels else strip.channels.reversed()
        val values = IntArray(Phone3aGlyphProfile.CHANNEL_COUNT)
        channels.take(count).forEach { values[it] = Phone3aGlyphProfile.FRAME_MAX }
        return GlyphFrame.of(values)
    }

    /** Two-second fill, one-second hold, then the engine clears the LEDs. */
    fun progress(
        strip: GlyphStrip,
        direction: GlyphFillDirection = GlyphFillDirection.FORWARD,
    ): GlyphAnimation = GlyphAnimation(List(180) { index ->
        indicatorLevel(strip, (index / 119f).coerceIn(0f, 1f), direction)
    })

    /** A rising and falling indicator, not a reading of the current audio volume. */
    fun volume(strip: GlyphStrip, style: VolumeIndicatorStyle = VolumeIndicatorStyle.FRACTIONAL_FILL): GlyphAnimation = GlyphAnimation(List(180) { index ->
        val amount = when {
            index < 60 -> index / 59f
            index < 90 -> 1f
            index < 150 -> 1f - (index - 90) / 59f
            else -> 0f
        }
        style.frame(strip, amount.coerceIn(0f, 1f))
    })

    /** Explicit replay of the established A1 -> B1 -> A2 choreography. */
    fun awakening(settled: Float, easing: (Float) -> Float): GlyphAnimation {
        require(settled.isFinite() && settled in 0f..1f)
        return GlyphAnimation(List(45) { index ->
            val time = index * 1000f / GlyphAnimation.FPS
            val values = IntArray(Phone3aGlyphProfile.CHANNEL_COUNT)
            GlyphStrip.entries.forEachIndexed { zone, strip ->
                val intensity = if (time < 530f) {
                    easing(((time - zone * 120f) / 290f).coerceIn(0f, 1f))
                } else {
                    1f + (settled - 1f) * easing(((time - 530f) / 190f).coerceIn(0f, 1f))
                }
                strip.channels.forEach { values[it] = (intensity.coerceIn(0f, 1f) * Phone3aGlyphProfile.FRAME_MAX).roundToInt() }
            }
            GlyphFrame.of(values)
        })
    }

    const val AUDIO_BANDS = 15
    /** Legacy simulated demo projection, in driver order. Live music uses coherent strip fills. */
    fun audioBandForChannel(channel: Int): Int {
        require(channel in 0 until Phone3aGlyphProfile.CHANNEL_COUNT)
        return channel * AUDIO_BANDS / Phone3aGlyphProfile.CHANNEL_COUNT
    }

    fun idleBands(): List<Float> = List(AUDIO_BANDS) { index ->
        0.12f + 0.20f * abs(sin(index * 0.74)).toFloat()
    }

    /** The same silent synthetic waveform drives the chart and physical frame. */
    fun audio(mode: Int): GlyphAnimation {
        require(mode in 0..2)
        return GlyphAnimation(List(504) { index ->
            val sample = index / 4.2
            val bands = FloatArray(AUDIO_BANDS) { band ->
                val wave = (0.5 + 0.5 * sin(sample * 0.31 + band * 0.53)).toFloat()
                val envelope = (0.5 + 0.5 * sin(sample * 0.17 + band * 0.98)).toFloat()
                val beat = (0.5 + 0.5 * sin(sample * PI / 5.0)).toFloat()
                when (mode) {
                    0 -> 0.13f + 0.87f * beat * beat * (0.45f + 0.55f * wave)
                    1 -> 0.10f + 0.90f * wave * envelope
                    else -> 0.10f + 0.90f * (1f - wave * envelope)
                }.coerceIn(0f, 1f)
            }
            GlyphFrame.of(IntArray(Phone3aGlyphProfile.CHANNEL_COUNT) { channel ->
                (bands[audioBandForChannel(channel)] * Phone3aGlyphProfile.FRAME_MAX).roundToInt()
            })
        })
    }

    fun audioBands(frame: GlyphFrame): List<Float> {
        val channels = frame.copyChannels()
        return List(AUDIO_BANDS) { band ->
            val channel = channels.indices.first { audioBandForChannel(it) == band }
            channels[channel].toFloat() / Phone3aGlyphProfile.FRAME_MAX
        }
    }
}
