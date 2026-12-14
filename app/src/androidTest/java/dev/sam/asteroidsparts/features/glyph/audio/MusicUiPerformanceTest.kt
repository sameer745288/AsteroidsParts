package dev.sam.asteroidsparts.features.glyph.audio

import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sam.asteroidsparts.features.glyph.audio.analysis.AudioAnalysisFrame
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicRenderClock
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationEngine
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.sin

/** Short independent comparison of UI work using identical synthetic input on both APKs.
 * Uses the real Activity frame clock (no Compose test clock), no audio/LED ownership or
 * settings writes. This is not a physical-capture, hardware or battery benchmark.
 * This class deliberately uses APIs also present in committed 80dc13e.
 */
@RunWith(AndroidJUnit4::class)
class MusicUiPerformanceTest {
    private enum class Scene { IDLE, LIVE_FREQUENCY, HIDDEN }

    @Test fun controlledSyntheticUiComparison() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val label = InstrumentationRegistry.getArguments().getString("glyphUiLabel") ?: "current"
        require(label.matches(Regex("[A-Za-z0-9_-]+")))
        val results = JSONArray()
        val active = mutableIntStateOf(-1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var producer: Job? = null
        val original = MusicLiveState.state.value
        val scenes = Scene.entries.toList() + Scene.entries.reversed()
        val repository = GlyphSettingsRepository.get(instrumentation.targetContext)
        val settings = GlyphSettings(musicVisualizerEnabled = true, brightnessLevel = 3,
            musicVisualizerMode = MusicVisualizationMode.BAND_INTENSITY,
            musicAnimationStyle = MusicAnimationStyle.BRIGHTNESS_PULSE)
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setShowWhenLocked(true)
                    activity.setTurnScreenOn(true)
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity.setContent {
                        AsteroidsPartsTheme {
                            key(active.intValue) {
                                if (active.intValue < 0 || scenes[active.intValue] == Scene.HIDDEN)
                                    Text("Synthetic music input · Music UI hidden")
                                else MusicAudioScreen(settings, repository, {})
                            }
                        }
                    }
                }
                for ((index, scene) in scenes.withIndex()) {
                    producer?.cancelAndJoin()
                    MusicLiveState.publish(MusicLiveSnapshot(monitorRunning = true))
                    if (scene != Scene.IDLE) producer = scope.launch { publishSyntheticMusic() }
                    scenario.onActivity { active.intValue = index }
                    delay(1500) // Layout/JIT warm-up; never part of the measured interval.
                    val statsBefore = Debug.getRuntimeStats()
                    val pssBefore = Debug.getPss()
                    val cpuBefore = Process.getElapsedCpuTime()
                    val began = SystemClock.elapsedRealtime()
                    delay(3000)
                    val duration = SystemClock.elapsedRealtime() - began
                    val cpu = Process.getElapsedCpuTime() - cpuBefore
                    val statsAfter = Debug.getRuntimeStats()
                    val row = JSONObject().put("label", label).put("scene", scene.name)
                        .put("repeat", if (index < Scene.entries.size) 1 else 2)
                        .put("durationMs", duration).put("processCpuMs", cpu)
                        .put("cpuPercentOneCore", cpu * 100.0 / duration)
                        .put("pssBeforeKiB", pssBefore).put("pssAfterKiB", Debug.getPss())
                        .put("syntheticInput", true).put("physicalCapture", false)
                        .put("activityResumed", scenario.state == Lifecycle.State.RESUMED)
                    for (stat in listOf("art.gc.bytes-allocated", "art.gc.gc-count", "art.gc.gc-time")) {
                        val before = statsBefore[stat]?.toLongOrNull()
                        val after = statsAfter[stat]?.toLongOrNull()
                        if (before != null && after != null) row.put(stat, after - before)
                    }
                    results.put(row)
                    Log.i("GlyphUiPerf", row.toString())
                }
            }
        } finally {
            producer?.cancelAndJoin()
            scope.cancel()
            MusicLiveState.publish(original)
            File(instrumentation.targetContext.cacheDir, "music-ui-perf-$label.json").writeText(results.toString(2))
        }
    }

    private suspend fun publishSyntheticMusic() {
        val engine = MusicVisualizationEngine().apply {
            configure(MusicVisualizationMode.BAND_INTENSITY, MusicAnimationStyle.BRIGHTNESS_PULSE, 0)
        }
        val clock = MusicRenderClock()
        var analysis = AudioAnalysisFrame.empty()
        var tick = 0
        var nextAnalysis = 0L
        var nextRender = 0L
        while (currentCoroutineContext().isActive) {
            val now = SystemClock.elapsedRealtime()
            if (now >= nextAnalysis) {
                val bands = DoubleArray(15) { .4 + .3 * sin(tick * .23 + it * .53) }
                analysis = AudioAnalysisFrame(bands, .3, .6, .6,
                    bands.take(5).sumOf { it * it }, bands.drop(5).take(6).sumOf { it * it },
                    bands.drop(11).sumOf { it * it }, 1.0, false, false, true, false, 0, null,
                    waveformTimestampMs = now, fftTimestampMs = now)
                engine.offer(analysis, now)
                tick++
                nextAnalysis = now + 50
            }
            if (now >= nextRender) {
                val frame: GlyphFrame = engine.render(now)
                MusicLiveState.publish(MusicLiveSnapshot(capturing = true, monitorRunning = true,
                    analysis = analysis, frame = frame, mode = MusicVisualizationMode.BAND_INTENSITY,
                    style = MusicAnimationStyle.BRIGHTNESS_PULSE))
                clock.rendered(now)
                nextRender = clock.deadline(now)
            }
            delay((minOf(nextAnalysis, nextRender) - SystemClock.elapsedRealtime()).coerceAtLeast(1))
        }
    }
}
