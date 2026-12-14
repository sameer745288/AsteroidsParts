package dev.sam.asteroidsparts.debug

import android.os.IBinder
import com.nothing.thirdparty.IGlyphService
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentOutput
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPersistentSource
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStreamMetrics
import dev.sam.asteroidsparts.features.glyph.engine.holdGlyphFrames
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import dev.sam.asteroidsparts.features.glyph.volume.MediaVolumeReading
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class GlyphVolumeAdapterTest {
    private class Bridge : IGlyphService {
        val opens = AtomicInteger()
        val closes = AtomicInteger()
        val sent = Channel<IntArray>(Channel.UNLIMITED)
        var beforeWrite: (IntArray) -> Unit = {}
        override fun asBinder(): IBinder? = null
        override fun register(value: String) = true
        override fun registerSDK(a: String, b: String) = true
        override fun openSession() { opens.incrementAndGet() }
        override fun closeSession() { closes.incrementAndGet() }
        override fun setFrameColors(values: IntArray) { beforeWrite(values); sent.trySend(values.copyOf()) }
    }
    private val volume = GlyphPersistentSource.VOLUME_INDICATOR

    @Test fun repeatedVolumeFramesKeepOneBinderSessionAndScaleExactlyOnceAtEveryBrightness() = runBlocking {
        withTimeout(10000) {
            for (brightness in 1..8) {
                val bridge = Bridge()
                val adapter = GlyphAdapterHardware(bridge, "test")
                val frames = Channel<GlyphPersistentOutput>(Channel.UNLIMITED)
                val metrics = GlyphStreamMetrics()
                val job = launch { holdGlyphFrames(adapter, frames.receiveAsFlow(), metrics,
                    trackedSource = volume, nowMillis = { 1000 }) }
                try {
                    for (index in listOf(5, 7, 10, 4)) {
                        val raw = MediaVolumeReading(index, 0, 15).frame()
                        frames.send(GlyphPersistentOutput(volume, raw, brightness, 2500))
                        val sent = bridge.sent.receive()
                        val original = raw.copyChannels()
                        for (channel in 0..35) assertEquals(original[channel] *
                            Phone3aGlyphProfile.driverBrightness(brightness) / 255, sent[channel])
                        assertTrue(sent.indices.filter { it !in 20..30 }.all { sent[it] == 0 })
                    }
                    assertEquals(1, bridge.opens.get())
                    assertEquals(0, bridge.closes.get())
                } finally { job.cancelAndJoin() }
                // The fake sends from inside render(). The writer records completion after it returns.
                assertEquals(4L, metrics.writes.get())
                assertTrue(bridge.sent.receive().all { it == 0 })
                assertEquals(1, bridge.closes.get())
            }
        }
    }

    @Test fun aPendingVolumeFrameThatExpiresDuringABlockedWriteIsNeverSent() = runBlocking {
        withTimeout(5000) {
            val bridge = Bridge()
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            val dataWrites = AtomicInteger()
            bridge.beforeWrite = { values ->
                if (values.any { it > 0 } && dataWrites.incrementAndGet() == 1) {
                    entered.countDown()
                    check(release.await(3, TimeUnit.SECONDS))
                }
            }
            val now = AtomicLong(1000)
            val frames = Channel<GlyphPersistentOutput>(Channel.UNLIMITED)
            val metrics = GlyphStreamMetrics()
            val job = launch { holdGlyphFrames(GlyphAdapterHardware(bridge, "test"), frames.receiveAsFlow(),
                metrics, trackedSource = volume, nowMillis = now::get) }
            try {
                frames.send(GlyphPersistentOutput(volume, MediaVolumeReading(5, 0, 15).frame(), 3, 2500))
                withContext(Dispatchers.IO) { assertTrue(entered.await(2, TimeUnit.SECONDS)) }
                frames.send(GlyphPersistentOutput(volume, MediaVolumeReading(8, 0, 15).frame(), 3, 2500))
                while (metrics.offered.get() < 2) yield()
                now.set(3000)
                frames.close()
                release.countDown()
                job.join()
                assertEquals(1, dataWrites.get())
                assertEquals(1, bridge.opens.get()); assertEquals(1, bridge.closes.get())
                assertTrue(bridge.sent.receive().any { it > 0 })
                assertTrue(bridge.sent.receive().all { it == 0 })
            } finally { release.countDown(); job.cancelAndJoin() }
        }
    }

    @Test fun volumeBinderFailureStillSendsCleanupZeroAndClosesTheSession() = runBlocking {
        val bridge = Bridge()
        bridge.beforeWrite = { if (it.any { value -> value > 0 }) throw IOException("binder write") }
        try {
            holdGlyphFrames(GlyphAdapterHardware(bridge, "test"), flowOf(
                GlyphPersistentOutput(volume, MediaVolumeReading(5, 0, 15).frame(), 3)))
            fail("expected failure")
        } catch (_: IOException) {
            assertEquals(1, bridge.opens.get()); assertEquals(1, bridge.closes.get())
            assertTrue(bridge.sent.receive().all { it == 0 })
        }
    }
}
