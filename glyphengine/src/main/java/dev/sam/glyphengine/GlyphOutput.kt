package dev.sam.glyphengine

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphSessionOwner
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphHardware
import java.io.FileInputStream

/** The one LED writer of this process, shared by both services. */
internal object GlyphOutput {
    // No fallback to unguarded sysfs or the legacy mmap device on an old kernel.
    val driver = GlyphSessionOwner(
        openGuard = { FileInputStream("/dev/aw20036_lease") },
        create = { Phone3aGlyphHardware() },
    )

    val camera: CameraLights = CameraLights(driver, SystemClock::elapsedRealtime, ::schedule)

    private val handler by lazy { Handler(HandlerThread("CameraLights").apply { start() }.looper) }
    private val update = Runnable { camera.update() }

    private fun schedule(delayMs: Long) {
        handler.removeCallbacks(update)
        handler.postDelayed(update, delayMs)
    }
}
