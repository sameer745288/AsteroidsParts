package dev.sam.asteroidsparts.features.glyph.audio

import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationDemo
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class MusicDemoLoaderTest {
    private val first = MusicDemoKey(MusicVisualizationMode.BEAT_TRIGGER, MusicAnimationStyle.BRIGHTNESS_PULSE)
    private val second = first.copy(style = MusicAnimationStyle.PROGRESS_FILL)
    private fun animation(value: Int = 1) = GlyphAnimation(listOf(GlyphFrame.uniform(value)))
    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Test fun openingOrObservingWithoutDemoDemandGeneratesNothing() {
        val scope = scope(); var calls = 0
        val loader = MusicDemoLoader(scope, generate = { calls++; animation() })
        try { repeat(100) { loader.request(null) }; assertEquals(0, calls); assertNull(loader.state.value) }
        finally { loader.close(); scope.cancel() }
    }

    @Test fun identicalActiveRequestsShareGenerationAndCompletedEntry() {
        val scope = scope(); val pending = CompletableDeferred<GlyphAnimation>(); var calls = 0
        val loader = MusicDemoLoader(scope, generate = { calls++; pending.await() })
        try {
            repeat(10) { loader.request(first) }; assertEquals(1, calls)
            val expected = animation(); pending.complete(expected)
            assertSame(expected, loader.state.value!!.animation)
            loader.request(null); assertNull(loader.state.value)
            loader.request(first); assertEquals(1, calls)
            assertSame(expected, loader.state.value!!.animation)
        } finally { loader.close(); scope.cancel() }
    }

    @Test fun cacheRetainsOnlyOneCompletedCombination() {
        val scope = scope(); val calls = mutableListOf<MusicDemoKey>()
        val loader = MusicDemoLoader(scope, generate = { calls += it; animation(calls.size) })
        try {
            loader.request(first); loader.request(second); loader.request(first)
            assertEquals(listOf(first, second, first), calls)
            assertEquals(first, loader.state.value!!.key)
        } finally { loader.close(); scope.cancel() }
    }

    @Test fun changingModeOrStyleRejectsLateNonCooperativeGeneration() {
        val scope = scope(); val pending = linkedMapOf<MusicDemoKey, CompletableDeferred<GlyphAnimation>>()
        val loader = MusicDemoLoader(scope, generate = { key ->
            withContext(NonCancellable) { pending.getOrPut(key) { CompletableDeferred() }.await() }
        })
        try {
            loader.request(first); loader.request(second)
            val expected = animation(2); pending.getValue(second).complete(expected)
            pending.getValue(first).complete(animation(1))
            assertEquals(second, loader.state.value!!.key)
            assertSame(expected, loader.state.value!!.animation)
            loader.request(null); loader.request(second)
            assertSame(expected, loader.state.value!!.animation) // Stale result did not replace the cache.
        } finally { pending.values.forEach { it.complete(animation()) }; loader.close(); scope.cancel() }
    }

    @Test fun stopCancelsGenerationWithoutPublishingOrKeepingAnActiveRequest() {
        val scope = scope(); var cancelled = false
        val loader = MusicDemoLoader(scope, generate = {
            try { awaitCancellation() } finally { cancelled = true }
        })
        try {
            loader.request(first); loader.request(null)
            assertTrue(cancelled); assertNull(loader.state.value)
        } finally { loader.close(); scope.cancel() }
    }

    @Test fun disposalRejectsLateResultsAndFurtherRequests() {
        val scope = scope(); val pending = CompletableDeferred<GlyphAnimation>(); var calls = 0
        val loader = MusicDemoLoader(scope, generate = {
            calls++; withContext(NonCancellable) { pending.await() }
        })
        try {
            loader.request(first); loader.close(); pending.complete(animation()); loader.request(second)
            assertNull(loader.state.value); assertEquals(1, calls)
        } finally { loader.close(); scope.cancel() }
    }

    @Test fun generationFailureIsReportedAndCanBeRetriedWithoutAStaleResult() {
        val scope = scope(); var attempts = 0; var failures = 0
        val loader = MusicDemoLoader(scope, generate = {
            if (++attempts == 1) error("synthetic failure") else animation()
        }, onFailure = { failures++ })
        try {
            loader.request(first); assertNull(loader.state.value); assertEquals(1, failures)
            loader.request(first); assertNotNull(loader.state.value); assertEquals(2, attempts)
        } finally { loader.close(); scope.cancel() }
    }

    @Test fun everyModeStyleRequestGeneratesOnlyItsSelectedCombination() {
        val scope = scope(); val calls = mutableListOf<MusicDemoKey>()
        val loader = MusicDemoLoader(scope, generate = { calls += it; MusicVisualizationDemo.create(it.mode, it.style) })
        try {
            for (mode in MusicVisualizationMode.entries) for (style in MusicAnimationStyle.entries) {
                val key = MusicDemoKey(mode, style); loader.request(key)
                assertEquals(key, loader.state.value!!.key)
                assertEquals(504, loader.state.value!!.animation.frameCount)
            }
            assertEquals(6, calls.size)
        } finally { loader.close(); scope.cancel() }
    }

    @Test fun generationChecksCancellationBetweenFrames() {
        var checked = 0
        try {
            MusicVisualizationDemo.create(first.mode, first.style) {
                if (++checked == 50) throw CancellationException("test cancellation")
            }
            fail("cancelled generation must not return an animation")
        } catch (_: CancellationException) { assertEquals(50, checked) }
    }
}
