package dev.sam.asteroidsparts.features.glyph.engine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import kotlinx.coroutines.*
import java.io.File
import java.io.StringReader

internal object GlyphEngineChecks {
    private fun animation() = GlyphAnimation((1..3).map { GlyphFrame.uniform(it) })
    private class Fake : GlyphHardware {
        val output = mutableListOf<Int>()
        var cleared = 0
        var afterRender: () -> Unit = {}
        override fun render(frame: GlyphFrame, brightnessLevel: Int) {
            output += frame.copyChannels()[0]
            afterRender()
        }
        override fun clear() { cleared++ }
    }
    private class Clock {
        var now = 0L
        fun engine(fake: Fake) = GlyphPlaybackEngine(fake, Dispatchers.Unconfined, { now }, { now += it })
    }

    fun parser() {
        val row = (0..35).joinToString(", ")
        val parsed = GlyphAnimation.parseCsv(StringReader("$row,\n$row\n"))
        check(parsed.frameCount == 2 && parsed[0].copyChannels().contentEquals(IntArray(36) { it }))
        for (bad in listOf("", "1,2", "$row,,", row.replaceFirst("0,", "4096,"), row.replaceFirst("0,", ","))) {
            check(runCatching { GlyphAnimation.parseCsv(StringReader(bad)) }.isFailure)
        }
    }
    fun playback() = runBlocking {
        val clock = Clock(); val fake = Fake()
        clock.engine(fake).play(animation(), 4, repeatCount = 2, reverse = true)
        check(fake.output == listOf(3, 2, 1, 3, 2, 1))
        check(clock.now == 100_000_000L && fake.cleared == 1)
    }
    fun dropsLateFrames() = runBlocking {
        val clock = Clock(); val fake = Fake()
        fake.afterRender = { if (fake.output.size == 1) clock.now += 35_000_000L }
        clock.engine(fake).play(animation(), 4)
        check(fake.output == listOf(1, 3))
        check(clock.now == 50_000_000L && fake.cleared == 1)
    }
    fun clearsOnFailure() = runBlocking {
        val clock = Clock(); val fake = Fake()
        fake.afterRender = { error("write failed") }
        check(runCatching { clock.engine(fake).play(animation(), 4) }.exceptionOrNull()?.message == "write failed")
        check(fake.cleared == 1)
    }
    fun clearsOnCancellation() = runBlocking {
        val fake = Fake()
        val waiting = CompletableDeferred<Unit>()
        val engine = GlyphPlaybackEngine(fake, Dispatchers.Unconfined, { 0L }, {
            waiting.complete(Unit)
            awaitCancellation()
        })
        val job = launch { engine.play(animation(), 4) }
        waiting.await()
        job.cancelAndJoin()
        check(fake.output == listOf(1) && fake.cleared == 1)
    }
    fun assets(root: File) {
        val files = root.walkTopDown().filter { it.isFile && it.extension == "csv" }.toList()
        check(files.isNotEmpty())
        val frames = files.sumOf { file -> file.reader().use { GlyphAnimation.parseCsv(it) }.frameCount }
        println("Parsed ${files.size} CSV files, $frames frames")
    }
}
