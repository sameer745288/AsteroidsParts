package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Test

class AlertPreviewPlanTest {
    private fun animation(vararg values: Int) = GlyphAnimation(values.map(GlyphFrame::uniform))
    private fun values(animation: GlyphAnimation) = List(animation.frameCount) { animation[it].copyChannels()[0] }

    @Test fun embeddedOnlyWhenSyncEnabled() {
        val embedded = animation(1, 2, 3)
        val selected = AlertPreviewPlan.animation(true, embedded, false) { error("Fallback must be lazy") }
        check(values(selected) == listOf(1, 2, 3))
        check(values(AlertPreviewPlan.animation(false, embedded, false) { animation(9, 8) }) == listOf(9, 8))
    }

    @Test fun missingMetadataUsesConfiguredPattern() {
        check(values(AlertPreviewPlan.animation(true, null, false) { animation(3, 4) }) == listOf(3, 4))
    }

    @Test fun reverseAppliesToEitherSource() {
        check(values(AlertPreviewPlan.animation(true, animation(1, 2, 3), true) { error("No fallback") }) == listOf(3, 2, 1))
        check(values(AlertPreviewPlan.animation(false, null, true) { animation(8, 9) }) == listOf(9, 8))
    }

    @Test fun longAnimationsAreCappedAfterDirectionSelection() {
        val source = GlyphAnimation(List(2000) { GlyphFrame.uniform(it) })
        val forward = AlertPreviewPlan.animation(true, source, false) { error("No fallback") }
        val reverse = AlertPreviewPlan.animation(true, source, true) { error("No fallback") }
        check(forward.frameCount == 1800 && reverse.frameCount == 1800)
        check(values(forward).first() == 0 && values(forward).last() == 1799)
        check(values(reverse).first() == 1999 && values(reverse).last() == 200)
    }

    @Test fun exactToneBytesArePreservedAcrossChunks() {
        val bytes = ByteArray(17000) { (it % 251).toByte() }
        val output = ByteArrayOutputStream()
        AlertPreviewPlan.copyTone(ByteArrayInputStream(bytes), output, {}, bytes.size)
        check(output.toByteArray().contentEquals(bytes))
    }

    @Test fun emptyAndOversizeToneRejected() {
        for (size in listOf(0, 9)) {
            val output = ByteArrayOutputStream()
            check(runCatching {
                AlertPreviewPlan.copyTone(ByteArrayInputStream(ByteArray(size)), output, {}, 8)
            }.isFailure)
            check(output.size() <= 8)
        }
    }

    @Test fun copyChecksCancellationBetweenChunks() {
        val output = ByteArrayOutputStream()
        var checks = 0
        val stop = IllegalStateException("cancelled")
        val failure = runCatching {
            AlertPreviewPlan.copyTone(ByteArrayInputStream(ByteArray(20000)), output, {
                if (++checks == 2) throw stop
            })
        }.exceptionOrNull()
        check(failure === stop && output.size() == 8192)
    }
}
