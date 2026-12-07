package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** A single preview owner across picker activities and debug diagnostics. */
internal val glyphPreviewLock = Mutex()

/** Release builds can render real frames without opening the hardware. */
internal object VisualOnlyGlyphHardware : GlyphHardware {
    override fun render(frame: GlyphFrame, brightnessLevel: Int) = Unit
    override fun clear() = Unit
}

internal suspend fun playGlyphPreview(
    context: Context,
    path: String,
    brightness: Float,
    reverse: Boolean,
    forwardReverse: Boolean,
    onTransport: (Boolean) -> Unit,
    onFrame: (GlyphFrame) -> Unit,
) {
    val animation = withContext(Dispatchers.IO) {
        val original = context.assets.open(path).reader().use { GlyphAnimation.parseCsv(it) }
        if (forwardReverse) GlyphAnimation(List(original.frameCount * 2) { i ->
            original[if (i < original.frameCount) i else original.frameCount * 2 - 1 - i]
        }) else original
    }
    playGeneratedGlyphPreview(context, animation, brightness, reverse && !forwardReverse, onTransport, onFrame)
}

/** Generated and CSV previews share the same exclusive hardware session. */
internal suspend fun playGeneratedGlyphPreview(
    context: Context,
    animation: GlyphAnimation,
    brightness: Float,
    reverse: Boolean = false,
    onTransport: (Boolean) -> Unit = {},
    onFrame: (GlyphFrame) -> Unit,
) = glyphPreviewLock.withLock {
    require(animation.frameCount <= 30 * GlyphAnimation.FPS) { "Preview exceeds 30 seconds" }
    val level = (1..Phone3aGlyphProfile.BRIGHTNESS_LEVEL_COUNT).minBy { level ->
        abs(Phone3aGlyphProfile.driverBrightness(level) / 255f - brightness)
    }
    withGlyphPreviewHardware(context.applicationContext) { hardware, physical ->
        onTransport(physical)
        GlyphPlaybackEngine(hardware).play(animation, level, reverse = reverse, onFrame = onFrame)
    }
}
