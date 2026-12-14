package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.resume

class MusicUiObservationTest {
    private class Clock {
        var now = 0L
        var waits = 0
        val pending = mutableListOf<Pair<Long, CancellableContinuation<Unit>>>()
        suspend fun wait(ms: Long) = suspendCancellableCoroutine<Unit> { continuation ->
            waits++
            val entry = now + ms to continuation
            pending += entry
            continuation.invokeOnCancellation { pending.remove(entry) }
        }
        fun advance(ms: Long) {
            now += ms
            val due = pending.filter { it.first <= now }
            pending.removeAll(due.toSet())
            due.forEach { if (it.second.isActive) it.second.resume(Unit) }
        }
    }
    private fun live(time: Long, frame: GlyphFrame = GlyphFrame.uniform(1000), silent: Boolean = false) =
        MusicLiveSnapshot(capturing = true, monitorRunning = true, frame = frame,
            analysis = AudioAnalysisFrame(DoubleArray(15) { if (silent) 0.0 else 0.5 },
                0.2, if (silent) 0.0 else 0.5, if (silent) 0.0 else 0.5,
                0.1, 0.1, 0.1, 1.0, silent, false, true, false, 0, null,
                waveformTimestampMs = time, fftTimestampMs = time))
    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Test fun inactiveObservationSchedulesNoTickerOrExpiry() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(MusicLiveSnapshot())
        val seen = mutableListOf<MusicLiveSnapshot>(); val scope = scope()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect { seen += it } }
            clock.advance(120_000)
            assertEquals(1, seen.size)
            assertEquals(0, clock.waits)
            assertTrue(clock.pending.isEmpty())
        } finally { scope.cancel() }
    }

    @Test fun frameChangesDoNotRestartAnalysisOrItsOneShotExpiry() = runBlocking {
        val clock = Clock(); val first = live(0); val source = MutableStateFlow(first)
        val seen = mutableListOf<MusicLiveSnapshot>(); val scope = scope()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect { seen += it } }
            repeat(100) { source.value = first.copy(frame = GlyphFrame.uniform(it + 1)) }
            assertEquals(1, seen.size)
            assertEquals(1, clock.waits)
            clock.advance(650)
            assertTrue(seen.last().available(clock.now))
            clock.advance(1)
            assertFalse(seen.last().capturing)
            assertTrue(seen.last().frame.isOff())
            assertTrue(clock.pending.isEmpty())
        } finally { scope.cancel() }
    }

    @Test fun newAnalysisExtendsFreshnessButNotWithAPollingLoop() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(0)); val scope = scope()
        val seen = mutableListOf<MusicLiveSnapshot>()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect { seen += it } }
            clock.advance(500); source.value = live(500)
            assertEquals(1, clock.pending.size)
            clock.advance(151); assertTrue(seen.last().capturing)
            clock.advance(500); assertFalse(seen.last().capturing)
            assertEquals(2, clock.waits)
        } finally { scope.cancel() }
    }

    @Test fun captureStopCancelsExpiryAndClearsTheDeviceProjection() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(0)); val scope = scope()
        val seen = mutableListOf<MusicLiveSnapshot>()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect { seen += it } }
            source.value = source.value.copy(capturing = false)
            assertFalse(seen.last().capturing)
            assertTrue(seen.last().frame.isOff())
            assertTrue(clock.pending.isEmpty())
            val count = seen.size; clock.advance(10000); assertEquals(count, seen.size)
        } finally { scope.cancel() }
    }

    @Test fun hiddenCollectorCancellationReleasesSubscriptionAndPendingDeadline() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(0)); val scope = scope()
        try {
            val job = scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect {} }
            assertEquals(1, source.subscriptionCount.value)
            job.cancelAndJoin()
            assertEquals(0, source.subscriptionCount.value)
            assertTrue(clock.pending.isEmpty())
        } finally { scope.cancel() }
    }

    @Test fun capturedSilenceIsLiveAndDoesNotAdmitADemo() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(0, silent = true)); val scope = scope()
        var latest = MusicLiveSnapshot()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect { latest = it } }
            assertTrue(latest.uiStatus(0).available)
            assertEquals(MusicPreviewSelection.Kind.LIVE,
                MusicPreviewSelection().select(true, true, latest.uiStatus(0).available, 0))
        } finally { scope.cancel() }
    }

    @Test fun staleDataStillWaits750msBeforeVisualOnlyFallback() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(0)); val scope = scope()
        var latest = MusicLiveSnapshot(); val selection = MusicPreviewSelection()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect { latest = it } }
            assertEquals(MusicPreviewSelection.Kind.LIVE, selection.select(true, true, latest, 0))
            clock.advance(651)
            assertEquals(MusicPreviewSelection.Kind.WAITING, selection.select(true, true, latest, clock.now))
            clock.advance(749)
            assertEquals(MusicPreviewSelection.Kind.WAITING, selection.select(true, true, latest, clock.now))
            clock.advance(1)
            assertEquals(MusicPreviewSelection.Kind.DEMO, selection.select(true, true, latest, clock.now))
            assertTrue(selection.visualOnlyDemo(false))
        } finally { scope.cancel() }
    }

    @Test fun invalidFutureAndStoppedInputsNeverScheduleFreshnessWork() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(1)); val scope = scope()
        val seen = mutableListOf<MusicLiveSnapshot>()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect { seen += it } }
            source.value = live(0).copy(analysis = AudioAnalysisFrame.empty())
            source.value = live(0).copy(capturing = false)
            assertEquals(0, clock.waits)
            assertTrue(seen.none { it.capturing })
        } finally { scope.cancel() }
    }

    @Test fun staticStatusDoesNotEmitForEachFftOrFrame() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(0)); val scope = scope()
        val seen = mutableListOf<MusicUiStatus>()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait)
                .map { it.uiStatus(clock.now) }.distinctUntilChanged().collect { seen += it } }
            repeat(10) { clock.advance(50); source.value = live(clock.now) }
            assertEquals(1, seen.size)
            source.value = source.value.copy(epoch = 1)
            assertEquals(2, seen.size)
        } finally { scope.cancel() }
    }

    @Test fun livePhoneUsesTheExactSharedFrameAndSuppressesEqualContents() = runBlocking {
        val source = MutableStateFlow(live(0)); val scope = scope(); val seen = mutableListOf<GlyphFrame>()
        try {
            scope.launch { source.musicUiFrames(MusicVisualizationMode.BEAT_TRIGGER,
                MusicAnimationStyle.BRIGHTNESS_PULSE, 0, { 0 }).collect { seen += it } }
            assertSame(source.value.frame, seen.single())
            source.value = live(0) // Different object, equal channels.
            assertEquals(1, seen.size)
            val next = GlyphFrame.of(IntArray(36) { it * 100 })
            source.value = live(0, next)
            assertSame(next, seen.last())
        } finally { scope.cancel() }
    }

    @Test fun modeStyleEpochAndFreshnessGuardLiveFrames() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(0)); val scope = scope()
        val seen = mutableListOf<GlyphFrame>()
        try {
            scope.launch { source.musicUiFrames(MusicVisualizationMode.BEAT_TRIGGER,
                MusicAnimationStyle.BRIGHTNESS_PULSE, 0, { clock.now }).collect { seen += it } }
            source.value = live(0).copy(epoch = 1); assertTrue(seen.last().isOff())
            source.value = live(0).copy(style = MusicAnimationStyle.PROGRESS_FILL); assertTrue(seen.last().isOff())
            source.value = live(0).copy(mode = MusicVisualizationMode.BAND_INTENSITY); assertTrue(seen.last().isOff())
            clock.advance(651); source.value = live(0); assertTrue(seen.last().isOff())
        } finally { scope.cancel() }
    }

    @Test fun stoppingPhoneObservationLeavesLiveFrequencyObservationIndependent() = runBlocking {
        val clock = Clock(); val source = MutableStateFlow(live(0)); val scope = scope()
        var frequency = MusicLiveSnapshot()
        try {
            scope.launch { source.musicUiAnalysis({ clock.now }, clock::wait).collect { frequency = it } }
            val phone = scope.launch { source.musicUiFrames(MusicVisualizationMode.BEAT_TRIGGER,
                MusicAnimationStyle.BRIGHTNESS_PULSE, 0, { clock.now }).collect {} }
            assertEquals(2, source.subscriptionCount.value)
            phone.cancelAndJoin()
            assertEquals(1, source.subscriptionCount.value)
            clock.advance(50); source.value = live(50)
            assertTrue(frequency.available(50))
            assertSame(source.value.analysis, frequency.analysis)
        } finally { scope.cancel() }
    }
}
