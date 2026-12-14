package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/** UI-only projection. Frame publications do not restart the analysis freshness deadline.
 * There is no periodic sampler: a fresh analysis schedules just one cancellable expiry.
 * Collectors belong to the visible screen, never to the capture or hardware owner.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<MusicLiveSnapshot>.musicUiAnalysis(
    nowMillis: () -> Long,
    wait: suspend (Long) -> Unit = { delay(it) },
): Flow<MusicLiveSnapshot> = map { it.copy(frame = GlyphFrame.Off) }
    .distinctUntilChanged()
    .transformLatest { live ->
        val now = nowMillis()
        emit(live.current(now))
        if (live.available(now)) {
            val expiry = checkNotNull(live.analysis.fftTimestampMs) + MusicLiveSnapshot.FRESH_MS + 1
            wait((expiry - nowMillis()).coerceAtLeast(1))
            emit(live.copy(capturing = false, analysis = AudioAnalysisFrame.empty()))
        }
    }

/** Stable presentation controls do not depend on every FFT result or rendered frame. */
internal data class MusicUiStatus(
    val available: Boolean = false,
    val monitorRunning: Boolean = false,
    val mode: MusicVisualizationMode = MusicVisualizationMode.BEAT_TRIGGER,
    val style: MusicAnimationStyle = MusicAnimationStyle.BRIGHTNESS_PULSE,
    val epoch: Long = 0,
)

internal fun MusicLiveSnapshot.uiStatus(nowMs: Long) = MusicUiStatus(
    available(nowMs), monitorRunning, mode, style, epoch,
)

/** Only an explicitly playing live phone preview subscribes to these physical frames.
 * The producer already renders at ~30 Hz; analysis-only and identical frames are skipped.
 */
internal fun Flow<MusicLiveSnapshot>.musicUiFrames(
    mode: MusicVisualizationMode,
    style: MusicAnimationStyle,
    epoch: Long,
    nowMillis: () -> Long,
): Flow<GlyphFrame> = map { live ->
    if (live.mode == mode && live.style == style && live.epoch == epoch && live.available(nowMillis()))
        live.frame else GlyphFrame.Off
}.distinctUntilChanged { previous, next -> previous.sameChannels(next) }
