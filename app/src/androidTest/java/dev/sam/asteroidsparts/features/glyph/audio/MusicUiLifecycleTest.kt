package dev.sam.asteroidsparts.features.glyph.audio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.components.ScaledGlyphPreview
import dev.sam.asteroidsparts.features.glyph.engine.toPreviewLevels
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphOptionPreviewCard
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real Activity frame clock and elapsedRealtime. Test inputs never start capture or playback. */
@RunWith(AndroidJUnit4::class)
class MusicUiLifecycleTest {
    private fun testWindow(block: suspend (ActivityScenario<ComponentActivity>) -> Unit) = runBlocking {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.setShowWhenLocked(true)
                it.setTurnScreenOn(true)
                it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            withTimeout(10_000) { block(scenario) }
        }
    }

    private fun live(level: Double = .5, epoch: Long = 0): MusicLiveSnapshot {
        val now = SystemClock.elapsedRealtime()
        return MusicLiveSnapshot(capturing = true, monitorRunning = true, epoch = epoch,
            frame = GlyphFrame.uniform(1500),
            analysis = AudioAnalysisFrame(DoubleArray(15) { level }, .2, .5, .5, .1, .1, .1,
                1.0, false, false, true, false, 0, null, waveformTimestampMs = now, fftTimestampMs = now))
    }

    @Test fun visibleCollectorsCancelOnPauseAndResumeFromFreshState() = testWindow { scenario ->
        val source = MutableStateFlow(MusicLiveSnapshot())
        val status = CompletableDeferred<State<MusicUiStatus>>()
        scenario.onActivity { activity ->
            activity.setContent {
                val analysis = rememberMusicAnalysis(source)
                val current = rememberMusicUiStatus(activity, analysis)
                SideEffect { status.complete(current) }
            }
        }
        val seen = status.await()
        source.subscriptionCount.first { it == 1 }
        source.value = live()
        snapshotFlow { seen.value }.first { it.available }
        scenario.moveToState(Lifecycle.State.CREATED)
        source.subscriptionCount.first { it == 0 }
        assertFalse(seen.value.available)
        source.value = MusicLiveSnapshot(epoch = 1)
        scenario.moveToState(Lifecycle.State.RESUMED)
        source.subscriptionCount.first { it == 1 }
        source.value = live(epoch = 2)
        snapshotFlow { seen.value }.first { it.available && it.epoch == 2L }
    }

    @Test fun stoppingPhoneFramesLeavesTheSharedFrequencyDisplayLive() = testWindow { scenario ->
        val source = MutableStateFlow(MusicLiveSnapshot())
        val playing = mutableStateOf(false)
        val demo = MutableStateFlow<GlyphFrame?>(null)
        val frequency = CompletableDeferred<State<FloatArray>>()
        val phone = MutableStateFlow<State<GlyphFrame>?>(null)
        scenario.onActivity { activity ->
            activity.setContent {
                val analysis = rememberMusicAnalysis(source)
                val status by rememberMusicUiStatus(activity, analysis)
                val levels = rememberMusicBandLevels(true, activity, analysis, demo)
                val frame = if (playing.value) rememberMusicPhoneFrame(activity, source,
                    MusicVisualizationMode.BEAT_TRIGGER, MusicAnimationStyle.BRIGHTNESS_PULSE, status.epoch)
                    else null
                SideEffect { frequency.complete(levels); phone.value = frame }
            }
        }
        val levels = frequency.await()
        source.subscriptionCount.first { it == 1 }
        source.value = live()
        snapshotFlow { levels.value }.first { bands -> bands.all { it == .5f } }
        playing.value = true
        source.subscriptionCount.first { it == 2 }
        val frame = phone.filterNotNull().first()
        source.value = live(.75)
        snapshotFlow { frame.value }.first { !it.isOff() }
        playing.value = false
        source.subscriptionCount.first { it == 1 }
        phone.first { it == null }
        source.value = live(.25)
        snapshotFlow { levels.value }.first { bands -> bands.all { it == .25f } }
        source.value = MusicLiveSnapshot()
        snapshotFlow { levels.value }.first { bands -> bands.all { it == 0f } }
    }

    @Test fun changingOnlyLedFramesDoesNotRecomposeTheCardOrAlterStaticArtwork() = testWindow { scenario ->
        val frame = mutableStateOf(GlyphFrame.Off)
        val compositions = AtomicInteger()
        scenario.onActivity { activity ->
            activity.setContent {
                AsteroidsPartsTheme {
                    val levels = remember { { frame.value.toPreviewLevels(.5f) } }
                    SideEffect { compositions.incrementAndGet() }
                    GlyphOptionPreviewCard(true, .5f, true, true, {}, levelsProvider = levels)
                }
            }
        }
        fun preview(view: View): ScaledGlyphPreview? {
            if (view is ScaledGlyphPreview) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) preview(view.getChildAt(i))?.let { return it }
            return null
        }
        suspend fun pixels(): Bitmap {
            val rendered = CompletableDeferred<Bitmap>()
            scenario.onActivity { activity ->
                val root = activity.findViewById<View>(android.R.id.content)
                root.postOnAnimation {
                    root.doOnPreDraw {
                        val view = requireNotNull(preview(root))
                        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                        view.draw(Canvas(bitmap))
                        rendered.complete(bitmap)
                    }
                    root.invalidate()
                }
            }
            return rendered.await()
        }
        val before = pixels()
        val count = compositions.get()
        frame.value = GlyphFrame.uniform(4095)
        val after = pixels()
        assertEquals(count, compositions.get())
        var changed = 0
        for (y in 0 until before.height) for (x in 0 until before.width) {
            if (before.getPixel(x, y) != after.getPixel(x, y)) {
                changed++
                assertTrue("Static lower artwork changed", y < before.height * .5f)
            }
        }
        assertTrue("LED update must reach the Android View", changed > 0)
        before.recycle()
        after.recycle()
    }
}
