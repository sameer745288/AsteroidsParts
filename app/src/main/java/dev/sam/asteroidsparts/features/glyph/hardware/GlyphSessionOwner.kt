package dev.sam.asteroidsparts.features.glyph.hardware

/**
 * The lock spans acquisition, blocking writes, blanking and final descriptor close.
 * Requires a kernel that restricts the two sysfs stores to the descriptor holder
 * and asserts reset on last close even if the owner process never runs cleanup.
 */
internal class GlyphSessionOwner(
    private val openGuard: () -> AutoCloseable,
    private val create: () -> GlyphHardware,
) {
    private var token: Any? = null
    private var guard: AutoCloseable? = null
    private var driver: GlyphHardware? = null
    private var previous: GlyphFrame? = null
    private var brightness = 0
    private var failed = false

    @Synchronized
    fun acquire(client: Any): Boolean {
        if (token != null || !arm()) return false
        if (failed || driver == null) {
            if (!blank()) {
                disarm()
                return false
            }
        } else {
            // The prior lease cleared, but a reset during idle could have lost active mode.
            // Start with an empty mode cache even when two leases are milliseconds apart.
            driver = try { create() } catch (_: Exception) {
                failed = true
                disarm()
                return false
            }
        }
        token = client
        return true
    }

    @Synchronized
    fun render(client: Any, channels: IntArray, level: Int): Boolean {
        if (token !== client || failed || level !in 1..Phone3aGlyphProfile.BRIGHTNESS_LEVEL_COUNT ||
            channels.size != Phone3aGlyphProfile.CHANNEL_COUNT ||
            channels.any { it !in 0..Phone3aGlyphProfile.FRAME_MAX }) return false
        val frame = GlyphFrame.of(channels)
        if (level == brightness && previous?.sameChannels(frame) == true) return true
        return try {
            checkNotNull(driver).render(frame, level)
            previous = frame
            brightness = level
            true
        } catch (_: Exception) {
            failed = true
            false
        }
    }

    @Synchronized
    fun release(client: Any): Boolean {
        if (token !== client) return false
        token = null
        return clearAndClose()
    }

    /** A delayed recovery request from a dead transport must never revoke a new lease.
     * A healthy idle owner already cleared on release. Only a cold/faulted one needs IO.
     */
    @Synchronized
    fun recoverIdle(): Boolean {
        if (token != null) return false
        return (!failed && driver != null) || clearAndClose()
    }

    /** Invalidate a known reset before accepting output from another token. */
    @Synchronized
    fun invalidate(): Boolean {
        token = null
        return clearAndClose()
    }

    private fun arm(): Boolean {
        if (guard != null) return true
        return try {
            guard = openGuard()
            true
        } catch (_: Exception) {
            failed = true
            false
        }
    }

    private fun disarm() {
        val held = checkNotNull(guard)
        guard = null
        try {
            held.close()
        } catch (_: Exception) {
            // Never retry close on a possibly recycled fd. Require a fresh open and clear.
            failed = true
        }
    }

    private fun clearAndClose(): Boolean {
        if (!arm()) return false
        try {
            blank()
        } finally {
            disarm()
        }
        return !failed
    }

    private fun blank(): Boolean {
        previous = null
        failed = true
        driver = null
        return try {
            val fresh = create()
            fresh.clear()
            driver = fresh
            failed = false
            true
        } catch (_: Exception) {
            false
        }
    }
}

internal object GlyphContract {
    const val VERSION = 2
    const val CLIENT = "dev.sam.asteroidsparts"
    const val ENGINE = "dev.sam.glyphengine"

    /** Phone (3a) and Phone (3a) Pro. Both have the same lights on the same bus. */
    private val MODELS = setOf("A059", "A059P")

    fun supported(device: String, model: String, systemUser: Boolean, installedInImage: Boolean,
        trustedPeer: Boolean, enabled: Boolean): Boolean =
        enabled && systemUser && installedInImage && trustedPeer && model in MODELS &&
            device.equals("asteroids", ignoreCase = true)
}
