package dev.sam.asteroidsparts.features.glyph.hardware

/** The lock spans each blocking write, including cleanup. Only a successful zero write can
 * reopen a faulted owner. A new driver instance also invalidates cached operating mode.
 */
internal class GlyphSessionOwner(private val create: () -> GlyphHardware) {
    private var token: Any? = null
    private var driver: GlyphHardware? = null
    private var previous: GlyphFrame? = null
    private var brightness = 0
    private var failed = false

    @Synchronized
    fun acquire(client: Any): Boolean {
        if (token != null) return false
        if (failed || driver == null) {
            if (!blank()) return false
        } else {
            // The prior lease cleared, but a reset during idle could have lost active mode.
            // Start with an empty mode cache even when two leases are milliseconds apart.
            driver = try { create() } catch (_: Exception) {
                failed = true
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
        return blank()
    }

    /** A delayed recovery request from a dead transport must never revoke a new lease.
     * A healthy idle owner already cleared on release. Only a cold/faulted one needs IO.
     */
    @Synchronized
    fun recoverIdle(): Boolean {
        if (token != null) return false
        return (!failed && driver != null) || blank()
    }

    /** Invalidate a known reset before accepting output from another token. */
    @Synchronized
    fun invalidate(): Boolean {
        token = null
        return blank()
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
    const val OWNER = "dev.sam.glyphowner"

    fun supported(device: String, model: String, systemUser: Boolean, installedInImage: Boolean,
        trustedPeer: Boolean, enabled: Boolean): Boolean =
        enabled && systemUser && installedInImage && trustedPeer && model == "A059" &&
            device.equals("asteroids", ignoreCase = true)
}
