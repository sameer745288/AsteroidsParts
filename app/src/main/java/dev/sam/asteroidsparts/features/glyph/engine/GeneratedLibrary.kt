package dev.sam.asteroidsparts.features.glyph.engine

import android.content.Context
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import java.io.File
import java.io.Writer
import java.nio.file.Files
import java.util.UUID

internal fun GlyphAnimation.writeCsv(writer: Writer, checkActive: () -> Unit = {}) {
    require(frameCount <= GlyphAnimation.MAX_FRAMES)
    repeat(frameCount) {
        checkActive()
        writer.write(get(it).copyChannels().joinToString(","))
        writer.write("\n")
    }
}

internal class GeneratedLibraryFullException : IllegalStateException("64 saved animations maximum")

/** Versioned, self-describing keys fit existing pattern fields. Only strict keys reach the filesystem. */
internal class GeneratedLibrary(private val root: File) {
    companion object {
        private val key = Regex("Generated 1 [A-Z_]{1,20} [A-Z_]{1,24} [0-9]{1,4}f [0-9a-f]{12}")
        fun isId(value: String): Boolean = key.matches(value)
    }

    fun list(): List<String> = root.listFiles().orEmpty().mapNotNull {
        it.nameWithoutExtension.takeIf { name -> it.extension == "csv" && key.matches(name) }
    }.sorted()

    private fun file(id: String): File {
        require(key.matches(id))
        return File(root, "$id.csv")
    }

    fun save(animation: GlyphAnimation, mode: String, style: String, checkActive: () -> Unit = {}): String {
        require(animation.frameCount <= 30 * GlyphAnimation.FPS)
        require(root.isDirectory || root.mkdirs())
        if (list().size >= 64) throw GeneratedLibraryFullException()
        val id = "Generated 1 $mode $style ${animation.frameCount}f ${UUID.randomUUID().toString().takeLast(12)}"
        val destination = file(id)
        val temp = File.createTempFile("clip", ".part", root)
        try {
            temp.bufferedWriter().use { animation.writeCsv(it, checkActive) }
            checkActive()
            Files.move(temp.toPath(), destination.toPath())
            return id
        } finally {
            temp.delete()
        }
    }

    fun remove(id: String) = file(id).delete()

    fun read(id: String): GlyphAnimation? = try {
        val input = file(id)
        require(input.length() in 1..324000L)
        GlyphAnimation.parseCsv(input.reader()).also {
            require(it.frameCount <= 1800 && id.split(' ')[4] == "${it.frameCount}f")
        }
    } catch (_: java.io.IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun Context.generatedLibrary() = GeneratedLibrary(File(filesDir, "glyph-clips"))

internal fun Context.loadPattern(path: String): GlyphAnimation {
    val name = path.substringAfterLast('/').removeSuffix(".csv")
    val asset = if (name.startsWith("Generated ")) {
        generatedLibrary().read(name)?.let { return it }
        if (path.startsWith("glyph/call/")) "glyph/call/Dolphin.csv" else "glyph/notification/Sharp.csv"
    } else path
    return assets.open(asset).reader().use { GlyphAnimation.parseCsv(it) }
}

internal fun GlyphSettings.assignClip(id: String, call: Boolean) = if (call)
    copy(callPattern = id, callReversed = false, callSync = false)
else copy(notificationPattern = id, notificationReversed = false, notificationSync = false)

internal fun GlyphSettings.withoutClip(id: String): GlyphSettings = copy(
    callPattern = if (callPattern == id) "Dolphin" else callPattern,
    notificationPattern = if (notificationPattern == id) "Sharp" else notificationPattern,
    flipPattern = if (flipPattern == id) "Default" else flipPattern,
    appCalls = appCalls.mapValues { (_, rule) -> if (rule.pattern == id) rule.copy(pattern = "Dolphin") else rule },
    contactCalls = contactCalls.filterValues { it.pattern != id },
    notificationApps = notificationApps.mapValues { (_, rule) ->
        rule.copy(pattern = rule.pattern?.takeUnless { it == id }, channels = rule.channels.mapValues { (_, channel) ->
            if (channel.pattern == id) channel.copy(pattern = null) else channel
        })
    },
)
