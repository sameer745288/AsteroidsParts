package dev.sam.asteroidsparts.debug

import com.nothing.thirdparty.IGlyphService
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStreamMetrics
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile

/** Debug only. The ROM's own brightness limit is applied on top of our relative intensity. */
internal class GlyphAdapterHardware(
    private val service: IGlyphService,
    private val packageName: String,
    private val metrics: GlyphStreamMetrics? = null,
    // Debug diagnostic only. Borrowed scaled values after the actual Binder call completes.
    private val onFrameSent: ((GlyphFrame, IntArray) -> Unit)? = null,
) : GlyphHardware {
    private var opened = false

    override fun render(frame: GlyphFrame, brightnessLevel: Int) {
        val ceiling = Phone3aGlyphProfile.driverBrightness(brightnessLevel)
        metrics?.brightness?.set(brightnessLevel.toLong())
        if (!opened) {
            check(service.register(packageName)) { "Registration rejected" }
            // Mark before opening so a partial failure still attempts cleanup.
            opened = true
            val openingReason = metrics?.openingReason() ?: "eligible_request"
            metrics?.transportFailed = false
            metrics?.openAttempts?.incrementAndGet()
            service.openSession()
            metrics?.sessionOpened(openingReason)
        }
        val channels = frame.copyChannels()
        for (i in channels.indices) channels[i] = channels[i] * ceiling / Phone3aGlyphProfile.DRIVER_MAX
        service.setFrameColors(channels)
        onFrameSent?.invoke(frame, channels)
    }

    override fun clear() {
        if (!opened) return
        try { service.setFrameColors(IntArray(Phone3aGlyphProfile.CHANNEL_COUNT)) }
        finally {
            metrics?.sessionClosing()
            try {
                service.closeSession()
                metrics?.closed?.incrementAndGet()
            } finally { opened = false }
        }
    }
}
