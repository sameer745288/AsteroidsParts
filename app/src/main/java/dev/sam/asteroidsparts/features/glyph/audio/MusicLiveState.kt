package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Immutable publication boundary. Debug producers own capture/analysis/rendering;
 * UI observers have no capture, playback or hardware ownership.
 */
internal data class MusicLiveSnapshot(
    val capturing: Boolean = false,
    val monitorRunning: Boolean = false,
    val analysis: AudioAnalysisFrame = AudioAnalysisFrame.empty(),
    val frame: GlyphFrame = GlyphFrame.Off,
    val mode: MusicVisualizationMode = MusicVisualizationMode.BEAT_TRIGGER,
    val style: MusicAnimationStyle = MusicAnimationStyle.BRIGHTNESS_PULSE,
    val epoch: Long = 0,
) {
    fun available(nowMs: Long): Boolean = capturing && analysis.validInput &&
        analysis.fftTimestampMs?.let { nowMs >= it && nowMs - it <= FRESH_MS } == true
    fun current(nowMs: Long): MusicLiveSnapshot =
        if (available(nowMs)) this else copy(capturing = false, frame = GlyphFrame.Off)

    companion object { const val FRESH_MS = 650L }
}

internal object MusicLiveState {
    private val mutable = MutableStateFlow(MusicLiveSnapshot())
    val state = mutable.asStateFlow()
    fun publish(value: MusicLiveSnapshot) { mutable.value = value }
}

/** Presentation selection only: captured silence is live, never a demo trigger.
 * Loss clears the old frame immediately, but demo admission waits 750 ms to avoid
 * rapid mode changes. A new capture/mode epoch never reuses a previous pulse.
 */
internal class MusicPreviewSelection(private val fallbackDelayMs: Long = 750) {
    enum class Kind { STOPPED, LIVE, WAITING, DEMO }
    var kind = Kind.STOPPED
        private set
    private var missingSince: Long? = null
    private var wasLive = false

    fun select(playing: Boolean, enabled: Boolean, live: MusicLiveSnapshot, nowMs: Long): Kind =
        select(playing, enabled, live.available(nowMs), nowMs)

    fun select(playing: Boolean, enabled: Boolean, liveAvailable: Boolean, nowMs: Long): Kind {
        if (!playing || !enabled) {
            missingSince = null; wasLive = false; kind = Kind.STOPPED
        } else if (liveAvailable) {
            wasLive = true; missingSince = null; kind = Kind.LIVE
        } else if (!wasLive) {
            kind = Kind.DEMO
        } else {
            val since = missingSince ?: nowMs.also { missingSince = it }
            kind = if (nowMs - since >= fallbackDelayMs) Kind.DEMO else Kind.WAITING
        }
        return kind
    }

    // A live-to-demo transition must not create a new physical demo after monitor Stop.
    fun visualOnlyDemo(monitorRunning: Boolean): Boolean = monitorRunning || wasLive

    fun fallbackAt(): Long? = missingSince?.plus(fallbackDelayMs)
}

internal data class ActiveAudioApp(val packageName: String, val label: String)
internal data class AudioSourceState(val apps: List<ActiveAudioApp> = emptyList(), val musicActive: Boolean = false) {
    val description: String get() = if (apps.isNotEmpty()) "Detected active media apps · global audio mix"
        else if (musicActive) "System audio · source unavailable" else "No active audio source"
}

/** Only published PLAYING local sessions are candidates, never installed-app guesses.
 * This does not attribute Visualizer's global output mix to any application.
 */
internal data class AudioSourceCandidate(val packageName: String, val label: String, val playing: Boolean, val local: Boolean)
internal fun selectAudioSources(candidates: List<AudioSourceCandidate>, musicActive: Boolean): AudioSourceState =
    AudioSourceState(candidates.asSequence().filter { it.playing && it.local && it.packageName.isNotBlank() }
        .distinctBy { it.packageName }.map { ActiveAudioApp(it.packageName, it.label.ifBlank { it.packageName }) }
        .sortedBy { it.packageName }.toList(), musicActive)
