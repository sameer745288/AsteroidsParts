package dev.sam.asteroidsparts.features.glyph.engine

import java.io.File
import java.nio.file.Files
import org.junit.Test

class PreviewCacheCleanupTest {
    @Test fun firstSweepRemovesOnlyOwnedAudioSnapshots() {
        val dir = Files.createTempDirectory("glyph-cache-test").toFile()
        try {
            val id = "12345678-1234-1234-1234-123456789abc"
            val owned = listOf("glyph-preview-$id.wav", "glyph-alert-$id.tone", "glyph-import-123.tmp")
            val unrelated = listOf("audio-123.tmp", "glyph-preview-note.wav", "other.tone")
            (owned + unrelated).forEach { File(dir, it).writeText("test") }
            val nested = File(dir, "glyph-import-456.tmp").apply { mkdir() }
            PreviewCacheCleanup().prepare(dir)
            check(owned.none { File(dir, it).exists() })
            check(unrelated.all { File(dir, it).isFile })
            check(nested.isDirectory)
        } finally { dir.deleteRecursively() }
    }

    @Test fun subsequentSweepNeverDeletesCurrentProcessSnapshots() {
        val dir = Files.createTempDirectory("glyph-cache-test").toFile()
        try {
            val cleanup = PreviewCacheCleanup()
            cleanup.prepare(dir)
            val live = File(dir, "glyph-alert-12345678-1234-1234-1234-123456789abc.tone")
            live.writeText("current")
            cleanup.prepare(dir)
            check(live.readText() == "current")
        } finally { dir.deleteRecursively() }
    }
}
