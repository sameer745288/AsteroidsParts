package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import kotlinx.coroutines.flow.combine

private val foregroundPreviews = ForegroundPreviewOwner()

/** Observe calls for the entire request, including tone preparation, visual-only
 * playback and queued admission. Actual event monitors retain their own policy. */
internal suspend fun runForegroundGlyphPreview(
    context: Context, attempt: PreviewAttempt, block: suspend () -> Unit,
) {
    val controller = GlyphController.get(context.applicationContext)
    if (controller.callReserved.value || controller.cellularRinging.value) return
    val interruptions = combine(controller.callReserved, controller.cellularRinging) { reserved, ringing ->
        reserved || ringing
    }
    foregroundPreviews.play(attempt, interruptions, block)
}
