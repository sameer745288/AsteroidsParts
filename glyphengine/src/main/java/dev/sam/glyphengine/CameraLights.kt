package dev.sam.glyphengine

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphSessionOwner
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile
import kotlin.math.roundToInt

/** A camera light and the intensities it shows at a given time. */
internal enum class CameraPattern(val durationMs: Long) {
    FILL(0), COUNTDOWN_3S(3_000), COUNTDOWN_10S(10_000);

    fun finished(elapsedMs: Long) = durationMs != 0L && elapsedMs >= durationMs

    /** The upper-left strip runs down over the whole countdown, the lower-left one every second. */
    fun channels(elapsedMs: Long): IntArray {
        val full = Phone3aGlyphProfile.FRAME_MAX
        if (this == FILL) return IntArray(Phone3aGlyphProfile.CHANNEL_COUNT) { full }
        val left = (durationMs - elapsedMs).coerceIn(0, durationMs)
        val strip = left.toFloat() / durationMs * UPPER_LEFT.count()
        val pulse = ((left + 999) % 1_000 + 1) / 1_000f
        return IntArray(Phone3aGlyphProfile.CHANNEL_COUNT) { channel ->
            val part = when {
                left == 0L -> 0f
                channel in UPPER_LEFT -> (strip - channel).coerceIn(0f, 1f)
                channel in LOWER_LEFT -> pulse
                else -> 0f
            }
            (part * full).roundToInt()
        }
    }

    companion object {
        private const val CAMERA_LIGHT = 106
        private val UPPER_LEFT = 0..19
        private val LOWER_LEFT = 31..35

        /** Every other code turns the light off. Phone (3a) has no recording light. */
        fun of(light: Int, code: Int): CameraPattern? = if (light != CAMERA_LIGHT) null else when (code) {
            11 -> FILL
            15 -> COUNTDOWN_3S
            43 -> COUNTDOWN_10S
            else -> null
        }
    }
}

/**
 * Shows the newest camera light while AsteroidsParts does not use the LEDs. AsteroidsParts never
 * waits for the camera: [withoutCamera] frees the LEDs before it acquires them.
 */
internal class CameraLights(
    private val driver: GlyphSessionOwner,
    private val nowMs: () -> Long,
    private val schedule: (delayMs: Long) -> Unit,
) {
    private class Request(val pattern: CameraPattern, val startedAt: Long)

    private val lease = Any()
    private val requests = LinkedHashMap<Any, Request>()
    private var held = false
    private var paused = false

    @Synchronized
    fun request(session: Any, pattern: CameraPattern?) {
        if (pattern != null && requests[session]?.pattern == pattern) return
        requests.remove(session)
        if (pattern != null) requests[session] = Request(pattern, nowMs())
        schedule(0)
    }

    @Synchronized
    fun clear() {
        requests.clear()
        schedule(0)
    }

    /** Runs [acquire] with the LEDs free. The camera stays off until [resume] if it succeeds. */
    fun withoutCamera(acquire: () -> Boolean): Boolean {
        synchronized(this) {
            paused = true
            letGo()
        }
        val acquired = try { acquire() } catch (error: RuntimeException) { resume(); throw error }
        if (!acquired) resume()
        return acquired
    }

    @Synchronized
    fun resume() {
        paused = false
        if (requests.isNotEmpty()) schedule(0)
    }

    /** Draws the current state. Blocking, so it runs on its own thread through [schedule]. */
    @Synchronized
    fun update() {
        val now = nowMs()
        requests.values.removeIf { it.pattern.finished(now - it.startedAt) }
        val top = requests.values.lastOrNull()
        if (paused || top == null) return letGo()
        if (!held) held = driver.acquire(lease)
        if (held && driver.render(lease, top.pattern.channels(now - top.startedAt), MAX_LEVEL)) {
            if (top.pattern.durationMs != 0L) schedule(FRAME_MS)
        } else {
            letGo()
            schedule(RETRY_MS)
        }
    }

    private fun letGo() {
        if (held) driver.release(lease)
        held = false
    }

    companion object {
        const val FRAME_MS = 33L
        const val RETRY_MS = 500L
        private const val MAX_LEVEL = Phone3aGlyphProfile.BRIGHTNESS_LEVEL_COUNT
    }
}
