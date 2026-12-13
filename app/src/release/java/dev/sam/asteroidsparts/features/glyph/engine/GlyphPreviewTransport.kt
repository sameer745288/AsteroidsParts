package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware

/** Native transport will be enabled after privileged ROM integration. */
internal suspend fun withGlyphPreviewHardware(
    context: Context,
    action: suspend (GlyphHardware, Boolean) -> Unit,
) = withGlyphPreviewHardware(context, null, action)

internal suspend fun withGlyphPreviewHardware(
    context: Context,
    streamMetrics: GlyphStreamMetrics?,
    action: suspend (GlyphHardware, Boolean) -> Unit,
) = action(VisualOnlyGlyphHardware, false)
