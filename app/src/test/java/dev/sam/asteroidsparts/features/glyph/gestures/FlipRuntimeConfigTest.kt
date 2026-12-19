package dev.sam.asteroidsparts.features.glyph.gestures

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.FlipRingerMode
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource
import org.junit.Test

class FlipRuntimeConfigTest {
    private val allowed = GlyphRuntimePolicy.Allowed(3)
    private val saved = GlyphSettings(flipToGlyphEnabled = true,
        flipAnimationEnabled = true, flipPattern = "Sharp", flipRingerMode = FlipRingerMode.SILENT)

    @Test fun disabledOrBlockedNeverRegistersEffectiveConfig() {
        check(FlipRuntimeConfig.from(null, allowed) == null)
        check(FlipRuntimeConfig.from(saved.copy(flipToGlyphEnabled = false), allowed) == null)
        check(FlipRuntimeConfig.from(saved.copy(enabled = false), allowed) == null)
        for (policy in GlyphRuntimePolicy.Blocked.entries) check(FlipRuntimeConfig.from(saved, policy) == null)
    }

    @Test fun customPatternIgnoresUnrelatedNotificationAndBrightnessChanges() {
        val initial = checkNotNull(FlipRuntimeConfig.from(saved, allowed))
        check(initial.pattern == "Sharp" && initial.notificationPattern == null)
        check(initial == FlipRuntimeConfig.from(saved.copy(notificationPattern = "Other", callPattern = "Other", brightnessLevel = 8), GlyphRuntimePolicy.Allowed(8)))
    }

    @Test fun explicitInheritanceRemainsReactive() {
        val inherited = saved.copy(flipPattern = GlyphPreviewSource.FORWARD_REVERSE)
        val first = checkNotNull(FlipRuntimeConfig.from(inherited, allowed))
        val next = checkNotNull(FlipRuntimeConfig.from(inherited.copy(notificationPattern = "Other"), allowed))
        check(first.notificationPattern == inherited.notificationPattern)
        check(next.notificationPattern == "Other" && first != next)
    }

    @Test fun disabledAnimationIgnoresBothPatternPreferences() {
        val disabled = saved.copy(flipAnimationEnabled = false)
        val first = checkNotNull(FlipRuntimeConfig.from(disabled, allowed))
        check(first.pattern == null && first.notificationPattern == null)
        check(first == FlipRuntimeConfig.from(disabled.copy(flipPattern = "Other", notificationPattern = "Other"), allowed))
        check(first != FlipRuntimeConfig.from(disabled.copy(flipRingerMode = FlipRingerMode.RING), allowed))
    }

    @Test fun effectiveFlipChangesStillInvalidateConfig() {
        val first = FlipRuntimeConfig.from(saved, allowed)
        check(first != FlipRuntimeConfig.from(saved.copy(flipPattern = "Other"), allowed))
        check(first != FlipRuntimeConfig.from(saved.copy(flipAnimationEnabled = false), allowed))
        check(first != FlipRuntimeConfig.from(saved.copy(flipRingerMode = FlipRingerMode.RING), allowed))
    }

    @Test fun duplicateAndInvalidSamplesCannotAdvancePostureDwell() {
        val detector = FlipDetector()
        check(detector.sample(0, 0f, 0f, -9.81f) == null)
        check(detector.sample(100_000_000, 0f, 0f, -9.81f) == null)
        repeat(20) { check(detector.sample(100_000_000, 0f, 0f, -9.81f) == null) }
        check(detector.sample(200_000_000, Float.NaN, 0f, -9.81f) == null)
        repeat(8) { check(detector.sample(300_000_000L + it * 100_000_000L, 0f, 0f, -9.81f) == null) }
        check(detector.sample(1_100_000_000, 0f, 0f, -9.81f) == true)
    }

    @Test fun facingSensorReportsOnlyFaceDownEdges() {
        val facing = ScreenFacingDetector()
        check(facing.sample(1f) == null)
        check(facing.sample(2f) == true)
        check(facing.sample(2f) == null)
        check(facing.sample(0f) == false)
        check(facing.sample(1f) == null)
        check(facing.sample(2f) == true)
        facing.reset()
        check(facing.sample(2f) == true)
    }
}
