package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackResult
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Release builds can render real frames without opening the hardware. */
internal object VisualOnlyGlyphHardware : GlyphHardware {
    override fun render(frame: GlyphFrame, brightnessLevel: Int) = Unit
    override fun clear() = Unit
}

internal suspend fun playGlyphPreview(
    context: Context,
    path: String,
    reverse: Boolean,
    forwardReverse: Boolean,
    onTransport: (Boolean) -> Unit,
    onFrame: (GlyphFrame) -> Unit,
) {
    val animation = withContext(Dispatchers.IO) {
        val original = context.loadPattern(path)
        if (forwardReverse) original.forwardReverse() else original
    }
    playGeneratedGlyphPreview(context, animation, reverse && !forwardReverse, onTransport, onFrame)
}

/** Generated and CSV previews share the same exclusive hardware session. */
internal suspend fun playGeneratedGlyphPreview(
    context: Context,
    animation: GlyphAnimation,
    reverse: Boolean = false,
    onTransport: (Boolean) -> Unit = {},
    onFrame: (GlyphFrame) -> Unit,
) {
    require(animation.frameCount <= 30 * GlyphAnimation.FPS) { "Preview exceeds 30 seconds" }
    val controller = GlyphController.get(context)
    val result = controller.play { level ->
        withGlyphPreviewHardware(context.applicationContext) { hardware, physical ->
            onTransport(physical)
            GlyphPlaybackEngine(hardware).play(animation, level, reverse = reverse, onFrame = onFrame)
        }
    }
    val reason = when (result) {
        is GlyphPlaybackResult.Blocked -> result.reason
        GlyphPlaybackResult.PolicyChanged -> controller.policy.value as? GlyphRuntimePolicy.Blocked
        GlyphPlaybackResult.Completed, GlyphPlaybackResult.Preempted -> null
    }
    val message = if (result == GlyphPlaybackResult.Preempted) "Glyph lights are in use by a call or Glyph Torch" else when (reason) {
        GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE -> "Glyph settings are still loading. Try again."
        GlyphRuntimePolicy.Blocked.MASTER_DISABLED -> "Turn on Glyph lights to play this"
        GlyphRuntimePolicy.Blocked.SCHEDULE -> "Glyph paused by schedule"
        GlyphRuntimePolicy.Blocked.POWER_SAVE -> "Glyph paused by Battery Saver"
        null -> null
    }
    if (message != null) withContext(Dispatchers.Main.immediate) {
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
    }
}
