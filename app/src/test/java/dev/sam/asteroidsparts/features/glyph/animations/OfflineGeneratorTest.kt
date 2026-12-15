package dev.sam.asteroidsparts.features.glyph.animations

import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.data.*
import dev.sam.asteroidsparts.features.glyph.engine.*
import dev.sam.asteroidsparts.features.glyph.controller.*
import dev.sam.asteroidsparts.features.glyph.hardware.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.io.StringWriter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineGeneratorTest {
    @get:Rule val folder = TemporaryFolder()
    private fun generator(rate: Int = 48000, mode: GeneratorMode = GeneratorMode.SMOOTH,
        style: MusicAnimationStyle = MusicAnimationStyle.BRIGHTNESS_PULSE) = OfflineGenerator(rate, mode, style)

    private fun OfflineGenerator.tone(hz: Int, frames: Int = 12) {
        repeat(rate * frames / 60) { accept(0.6 * sin(2 * PI * hz * count / rate)) }
    }

    @Test fun separatesRegionsAndMapsChannels() {
        listOf(120, 960, 6000).forEachIndexed { index, hz ->
            val stream = generator()
            stream.tone(hz)
            val frame = stream.latest
            val powers = listOf(frame.bassEnergy, frame.midrangeEnergy, frame.trebleEnergy)
            assertEquals(powers.maxOrNull(), powers[index])
            val values = stream.finish()[11].copyChannels()
            val strips = listOf(values[0], values[20], values[31])
            assertEquals(strips.maxOrNull(), strips[index])
            assertTrue(strips[index] > 0)
        }
    }

    @Test fun silenceAndTransientWithoutPeriodicBeats() {
        val stream = generator(mode = GeneratorMode.BEATS)
        stream.tone(0)
        assertEquals(0L, stream.latest.beatCount)
        stream.tone(120, 60)
        assertEquals(1L, stream.latest.beatCount)
        val clip = stream.finish()
        assertTrue((0..11).all { clip[it].isOff() })
        assertFalse(clip[13].isOff())
        assertTrue(clip[71].isOff())
    }

    @Test fun signedStereoAndFloatPcmUseSampleClock() {
        val stream = generator(44100)
        val buffer = ByteBuffer.allocate(735 * 4).order(ByteOrder.nativeOrder())
        repeat(735) { buffer.putShort(16384).putShort(-16384) }
        buffer.flip()
        stream.consume(buffer, 2, false)
        assertEquals(0.0, stream.latest.rmsAmplitude, 0.0)
        buffer.clear()
        repeat(735) { buffer.putFloat(0.5f) }
        buffer.flip()
        stream.consume(buffer, 1, true)
        assertEquals(16L, stream.latest.fftTimestampMs)
        assertTrue(stream.latest.rmsAmplitude > 0.4)
        assertEquals(2, stream.finish().frameCount)
    }

    @Test fun deterministicAllModesAndStylesRoundTrip() {
        for (mode in GeneratorMode.entries) for (style in MusicAnimationStyle.entries) {
            fun render() = generator(48000, mode, style).apply { tone(0, 3); tone(960) }.finish()
            val animation = render()
            val other = render()
            val csv = StringWriter().also { animation.writeCsv(it) }.toString()
            val parsed = GlyphAnimation.parseCsv(csv.reader())
            assertEquals(15, parsed.frameCount)
            assertTrue((3..14).any { !animation[it].isOff() })
            repeat(15) { i ->
                assertTrue(parsed[i].sameChannels(animation[i]))
                assertTrue(parsed[i].sameChannels(other[i]))
                assertTrue(parsed[i].copyChannels().all { it in 0..4095 })
            }
        }
    }

    @Test fun longNotificationFlipFitsPhysicalSession() {
        val stream = generator(8000)
        stream.tone(120, 960)
        val original = stream.finish()
        val mirrored = original.forwardReverse()
        assertEquals(1800, mirrored.frameCount)
        assertTrue(mirrored[899].sameChannels(original[899]))
        assertTrue(mirrored[900].sameChannels(original[899]))
        assertTrue(mirrored[1799].sameChannels(original[0]))
    }

    @Test fun partialFinalFrameAndLimits() {
        val stream = generator(8000)
        repeat(8001) { stream.accept(0.0) }
        assertEquals(61, generator(8000).apply { repeat(8001) { accept(0.0) } }.finish().frameCount)
        repeat(8000 * 29 - 1) { stream.accept(0.0) }
        assertThrows(IllegalArgumentException::class.java) { stream.accept(0.0) }
        assertThrows(IllegalArgumentException::class.java) { generator(192000) }
        assertThrows(IllegalArgumentException::class.java) { generator().consume(ByteBuffer.allocate(3), 2, false) }
    }

    @Test fun cancellationAndUnsafeKeysDoNotLeaveOutput() {
        val store = GeneratedLibrary(folder.root)
        val animation = generator().apply { tone(440) }.finish()
        var checks = 0
        assertThrows(CancellationException::class.java) {
            store.save(animation, "BEATS", "PROGRESS_FILL") { if (++checks == 3) throw CancellationException() }
        }
        assertTrue(folder.root.listFiles()!!.isEmpty())
        assertNull(store.read("../clip"))
        assertThrows(IllegalArgumentException::class.java) { store.remove("../clip") }
    }

    @Test fun replayReopenedFileThroughCoordinatorAtSavedBrightness() = runBlocking {
        val store = GeneratedLibrary(folder.root)
        val original = generator().apply { tone(960) }.finish()
        val id = store.save(original, "SMOOTH", "BRIGHTNESS_PULSE")
        val restored = checkNotNull(GeneratedLibrary(folder.root).read(id))
        var now = 0L
        var written = 0
        var cleared = false
        val hardware = object : GlyphHardware {
            override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                assertEquals(5, brightnessLevel)
                assertTrue(original[written++].sameChannels(frame))
            }
            override fun clear() { cleared = true }
        }
        val engine = GlyphPlaybackEngine(hardware, nowNanos = { now }, waitNanos = { now += it })
        val owner = GlyphPlaybackCoordinator(MutableStateFlow(GlyphRuntimePolicy.Allowed(5)))
        assertEquals(GlyphPlaybackResult.Completed, owner.play { engine.play(restored, it) })
        assertEquals(200_000_000L, now)
        assertEquals(12, written)
        assertTrue(cleared)
    }

    @Test fun persistenceAssignmentAndDeletionFallback() {
        val store = GeneratedLibrary(folder.root)
        val animation = generator().apply { tone(440) }.finish()
        val id = store.save(animation, "SMOOTH", "BRIGHTNESS_PULSE")
        val reopened = GeneratedLibrary(folder.root)
        assertEquals(listOf(id), reopened.list())
        assertTrue(reopened.read(id)!![8].sameChannels(animation[8]))
        val settings = GlyphSettings().assignClip(id, true).assignClip(id, false)
        assertEquals("glyph/call/$id.csv", GlyphPreviewSource.resolve("call", settings.callPattern).path)
        assertFalse(settings.callSync)
        assertEquals(id, settings.notificationPattern)
        folder.root.resolve("$id.csv").writeText("broken")
        assertNull(store.read(id))
        assertTrue(store.remove(id))
        assertNull(store.read(id))
        val fallback = settings.withoutClip(id)
        assertEquals("Dolphin", fallback.callPattern)
        assertEquals("Sharp", fallback.notificationPattern)
        assertEquals("Ripple", settings.copy(callPattern = "Ripple").withoutClip(id).callPattern)
    }
}
