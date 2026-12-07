package dev.sam.asteroidsparts.features.glyph.hardware

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption

internal fun interface GlyphNodeWriter {
    @Throws(IOException::class)
    fun write(node: Path, payload: String)
}

/** Never creates nodes or appends text; the driver owns all sysfs attributes. */
internal object SysfsGlyphNodeWriter : GlyphNodeWriter {
    override fun write(node: Path, payload: String) {
        Files.newOutputStream(node, StandardOpenOption.WRITE).use { stream ->
            stream.write(payload.toByteArray(Charsets.US_ASCII))
        }
    }
}

/** Explicitly constructed by the future exclusive hardware owner; not wired to any UI/service yet. */
internal class Phone3aGlyphHardware(
    private val writer: GlyphNodeWriter = SysfsGlyphNodeWriter,
    private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) : GlyphHardware {
    private val root = Paths.get("/sys/class/leds/aw20036_led")
    private val modeNode = root.resolve("operating_mode")
    private val frameNode = root.resolve("frame_brightness")
    private var lastModeWriteMs: Long? = null
    private val lock = Any()

    override fun render(frame: GlyphFrame, brightnessLevel: Int) {
        // Validate and serialize before any I/O. Frame is immutable.
        writeFrame(frame.toDriverPayload(brightnessLevel))
    }

    /** Explicit all-off; no settings or Essential Notification overlays at this layer. */
    override fun clear() {
        writeFrame(GlyphFrame.Off.toDriverPayload(1))
    }

    private fun writeFrame(payload: String) = synchronized(lock) {
        try {
            val now = monotonicMillis()
            val previous = lastModeWriteMs
            if (previous == null || now < previous ||
                now - previous >= Phone3aGlyphProfile.MODE_REFRESH_MS) {
                writer.write(modeNode, "1")
                lastModeWriteMs = monotonicMillis()
            }
            writer.write(frameNode, payload)
        } catch (e: IOException) {
            // Do not report success or cache a potentially stale controller mode.
            lastModeWriteMs = null
            throw e
        } catch (e: SecurityException) {
            lastModeWriteMs = null
            throw e
        }
    }
}
