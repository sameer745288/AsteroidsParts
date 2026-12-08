package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlin.math.abs
import kotlin.math.roundToInt

internal object GlyphGeneratedChecks {
    fun stripIsolation() {
        check(GlyphStrip.UPPER_LEFT.channels == 0..19)
        check(GlyphStrip.RIGHT.channels == 20..30)
        check(GlyphStrip.LOWER_LEFT.channels == 31..35)
        check(GlyphStrip.entries.flatMap { it.channels.toList() }.sorted() == (0..35).toList())
        for (strip in GlyphStrip.entries) {
            for (step in 0..100) {
                val frame = GlyphGeneratedPatterns.level(strip, step / 100f)
                val values = frame.copyChannels()
                check(values.indices.filter { it !in strip.channels }.all { values[it] == 0 })
                check(abs(strip.fraction(frame) - step / 100f) < 0.001f)
                check(values.all { it in 0..Phone3aGlyphProfile.FRAME_MAX })
                val preview = frame.previewChannels(1f)
                check(preview.size == 36)
                check(preview.indices.all { abs(preview[it] - values[it] / 4095f) < 0.0001f })
                check(preview.indices.filter { it !in strip.channels }.all { preview[it] == 0f })
                if (step == 50) {
                    check(preview[strip.channels.first] == 1f)
                    check(preview[strip.channels.last] == 0f)
                }
                if (step == 100) check(strip.channels.all { values[it] == Phone3aGlyphProfile.FRAME_MAX })
            }
        }
        for (bad in listOf(-0.1f, 1.1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            check(runCatching { GlyphGeneratedPatterns.level(GlyphStrip.UPPER_LEFT, bad) }.isFailure)
        }
    }

    fun reverseFill() {
        for (strip in GlyphStrip.entries) {
            for (step in 0..100) {
                val forward = GlyphGeneratedPatterns.level(strip, step / 100f)
                val reverse = GlyphGeneratedPatterns.level(strip, step / 100f, GlyphFillDirection.REVERSE)
                val f = forward.copyChannels()
                val r = reverse.copyChannels()
                check(strip.channels.all { r[it] == f[strip.channels.first + strip.channels.last - it] })
                check(r.indices.filter { it !in strip.channels }.all { r[it] == 0 })
                check(abs(strip.fraction(reverse) - step / 100f) < 0.001f)
                val preview = reverse.previewChannels(1f)
                check(preview.indices.all { abs(preview[it] - r[it] / 4095f) < 0.0001f })
            }
            val animation = GlyphGeneratedPatterns.progress(strip, GlyphFillDirection.REVERSE)
            check(animation.frameCount == 180)
            check(strip.fraction(animation[0]) == 0f)
            check(strip.fraction(animation[119]) == 1f && strip.fraction(animation[179]) == 1f)
            check(animation[59].copyChannels()[strip.channels.last] == 4095)
            check(animation[59].copyChannels()[strip.channels.first] == 0)
            for (i in 1 until animation.frameCount) {
                check(strip.fraction(animation[i]) >= strip.fraction(animation[i - 1]))
            }
        }
    }

    fun indicatorLength() {
        for (strip in GlyphStrip.entries) for (direction in GlyphFillDirection.entries) {
            val order = if (direction == GlyphFillDirection.FORWARD) strip.channels.toList() else strip.channels.reversed().toList()
            val n = order.size
            for (pct in 0..100) {
                val requested = pct / 100f
                val frame = GlyphGeneratedPatterns.indicatorLevel(strip, requested, direction)
                val values = frame.copyChannels()
                val count = (requested * n).roundToInt()
                check(order.take(count).all { values[it] == Phone3aGlyphProfile.FRAME_MAX })
                check(order.drop(count).all { values[it] == 0 })
                check(values.indices.filter { it !in strip.channels }.all { values[it] == 0 })
                check(abs(strip.fraction(frame) - requested) <= 0.5f / n + 0.00001f)
                val preview = frame.previewChannels(1f)
                check(preview.indices.all { preview[it] == if (values[it] == 0) 0f else 1f })
            }
        }
    }

    fun indicatorTiming() {
        for (strip in GlyphStrip.entries) {
            val progress = GlyphGeneratedPatterns.progress(strip)
            check(progress.frameCount == 180)
            check(strip.fraction(progress[0]) == 0f)
            check(strip.fraction(progress[119]) == 1f && strip.fraction(progress[179]) == 1f)
            for (i in 1 until progress.frameCount) {
                check(strip.fraction(progress[i]) >= strip.fraction(progress[i - 1]))
                check(progress[i].copyChannels().withIndex().all { (channel, value) -> channel in strip.channels || value == 0 })
            }
            val volume = GlyphGeneratedPatterns.volume(strip)
            check(volume.frameCount == 180)
            check(strip.fraction(volume[0]) == 0f && strip.fraction(volume[59]) == 1f)
            check(strip.fraction(volume[90]) == 1f && strip.fraction(volume[149]) == 0f)
            check(volume[179].copyChannels().all { it == 0 })
        }
    }

    fun waveform() {
        check(GlyphGeneratedPatterns.idleBands().size == 15)
        for (mode in 0..2) {
            val animation = GlyphGeneratedPatterns.audio(mode)
            check(animation.frameCount == 504)
            check(!animation[0].copyChannels().contentEquals(animation[100].copyChannels()))
            for (i in 0 until animation.frameCount) {
                val bands = GlyphGeneratedPatterns.audioBands(animation[i])
                check(bands.size == 15 && bands.all { it in 0f..1f })
                check(animation[i].copyChannels().withIndex().all { (channel, value) ->
                    abs(value / 4095f - bands[channel * 15 / 36]) < 0.0001f
                })
            }
        }
        check(runCatching { GlyphGeneratedPatterns.audio(3) }.isFailure)
    }

    fun awakening() {
        val animation = GlyphGeneratedPatterns.awakening(0.6f) { it }
        check(animation.frameCount == 45)
        check(animation[0].copyChannels().all { it == 0 })
        val first = animation[6]
        check(GlyphStrip.UPPER_LEFT.fraction(first) > 0f)
        check(GlyphStrip.RIGHT.fraction(first) == 0f && GlyphStrip.LOWER_LEFT.fraction(first) == 0f)
        val second = animation[12]
        check(GlyphStrip.RIGHT.fraction(second) > 0f && GlyphStrip.LOWER_LEFT.fraction(second) == 0f)
        check(animation[32].copyChannels().all { it > 4000 })
        check(animation[44].copyChannels().all { abs(it / 4095f - 0.6f) < 0.001f })
    }
}
