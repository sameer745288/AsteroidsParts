package dev.sam.asteroidsparts.features.glyph.hardware

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Pure JVM checks, also executable outside the Android Gradle build. */
internal object GlyphHardwareChecks {
    private class FakeWriter : GlyphNodeWriter {
        val writes = mutableListOf<Pair<String, String>>()
        var failNode: String? = null
        override fun write(node: Path, payload: String) {
            val name = node.fileName.toString()
            writes += name to payload
            if (failNode == name) throw IOException("Injected failure: $name")
        }
    }

    private inline fun <reified E : Throwable> expectFailure(block: () -> Unit) {
        try { block() } catch (e: Throwable) {
            check(e is E) { "Expected ${E::class.java.simpleName}, got $e" }
            return
        }
        error("Expected ${E::class.java.simpleName}")
    }

    fun frameValidationAndSnapshot() {
        expectFailure<IllegalArgumentException> { GlyphFrame.of(IntArray(35)) }
        expectFailure<IllegalArgumentException> { GlyphFrame.of(IntArray(37)) }
        expectFailure<IllegalArgumentException> { GlyphFrame.uniform(-1) }
        expectFailure<IllegalArgumentException> { GlyphFrame.uniform(4096) }
        val input = IntArray(36) { 4095 }
        val frame = GlyphFrame.of(input)
        input.fill(0)
        check(frame.toDriverPayload(8) == List(36) { "255" }.joinToString(" "))
    }

    fun brightnessAndChannelOrder() {
        val levels = listOf(31, 62, 93, 124, 155, 186, 217, 255)
        levels.forEachIndexed { index, expected ->
            check(Phone3aGlyphProfile.driverBrightness(index + 1) == expected)
            val frame = GlyphFrame.of(IntArray(36) { if (it == 20) 4095 else if (it == 21) 2048 else 0 })
            val output = frame.toDriverPayload(index + 1).split(' ').map(String::toInt)
            check(output == List(36) { if (it == 20) expected else if (it == 21) 2048 * expected / 4095 else 0 })
            check(GlyphFrame.Off.toDriverPayload(index + 1) == List(36) { "0" }.joinToString(" "))
        }
        expectFailure<IllegalArgumentException> { GlyphFrame.Off.toDriverPayload(0) }
        expectFailure<IllegalArgumentException> { GlyphFrame.Off.toDriverPayload(9) }
    }

    fun modeRefreshAndClear() {
        val writer = FakeWriter()
        var now = 0L
        val hardware = Phone3aGlyphHardware(writer) { now }
        check(writer.writes.isEmpty())
        expectFailure<IllegalArgumentException> { hardware.render(GlyphFrame.Off, 9) }
        check(writer.writes.isEmpty())
        hardware.render(GlyphFrame.uniform(4095), 1)
        check(writer.writes == listOf("operating_mode" to "1", "frame_brightness" to List(36) { "31" }.joinToString(" ")))
        now = 999
        hardware.render(GlyphFrame.uniform(4095), 8)
        check(writer.writes.count { it.first == "operating_mode" } == 1)
        now = 1_000
        hardware.clear()
        check(writer.writes.takeLast(2) == listOf("operating_mode" to "1", "frame_brightness" to List(36) { "0" }.joinToString(" ")))
    }

    fun failuresPropagateAndRetryMode() {
        val writer = FakeWriter()
        val hardware = Phone3aGlyphHardware(writer) { 0L }
        writer.failNode = "operating_mode"
        expectFailure<IOException> { hardware.clear() }
        check(writer.writes.map { it.first } == listOf("operating_mode"))
        writer.failNode = "frame_brightness"
        expectFailure<IOException> { hardware.clear() }
        writer.failNode = null
        hardware.clear()
        check(writer.writes.map { it.first } == listOf("operating_mode", "operating_mode", "frame_brightness", "operating_mode", "frame_brightness"))
    }

    fun missingNodeIsNotCreated() {
        val dir = Files.createTempDirectory("glyph-test-")
        val missing = dir.resolve("missing")
        try {
            expectFailure<IOException> { SysfsGlyphNodeWriter.write(missing, "1") }
            check(!Files.exists(missing))
        } finally {
            Files.deleteIfExists(missing)
            Files.deleteIfExists(dir)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        frameValidationAndSnapshot()
        brightnessAndChannelOrder()
        modeRefreshAndClear()
        failuresPropagateAndRetryMode()
        missingNodeIsNotCreated()
        println("PASS: 5 Glyph hardware checks")
    }
}
