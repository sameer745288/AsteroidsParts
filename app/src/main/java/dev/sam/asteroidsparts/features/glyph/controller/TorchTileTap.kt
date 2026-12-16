package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Main-thread entry point. A cold-start tap may wait briefly, but never survives a
 * settings read failure or timeout. The caller still applies the current runtime policy. */
internal class TorchTileTap(
    private val scope: CoroutineScope,
    private val settings: StateFlow<GlyphSettingsState>,
    private val timeoutMs: Long = 750L,
    private val onEvent: (String) -> Unit = {},
    private val toggle: () -> Unit,
) {
    private var pending: Job? = null

    fun submit() {
        // Two taps before readiness cancel each other, not a later hardware request.
        if (pending?.isActive == true) {
            cancel()
            onEvent("startup tap cancelled by second tap")
            return
        }
        when (settings.value) {
            is GlyphSettingsState.Ready -> toggle()
            GlyphSettingsState.Unavailable -> onEvent("reject settings unavailable")
            GlyphSettingsState.Loading -> {
                onEvent("startup tap deferred")
                pending = scope.launch {
                    val ready = withTimeoutOrNull(timeoutMs) {
                        settings.first { it != GlyphSettingsState.Loading }
                    }
                    if (ready is GlyphSettingsState.Ready) {
                        onEvent("startup tap ready")
                        toggle()
                    } else {
                        onEvent("startup tap expired or settings unavailable")
                    }
                }
            }
        }
    }

    fun cancel() {
        pending?.cancel()
        pending = null
    }
}
