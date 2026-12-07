package dev.sam.asteroidsparts.debug

import com.nothing.thirdparty.IGlyphService
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphHardware
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile

/** Debug only. The ROM's own brightness limit is applied on top of our relative intensity. */
internal class GlyphAdapterHardware(
    private val service: IGlyphService,
    private val packageName: String,
) : GlyphHardware {
    private var opened = false

    override fun render(frame: GlyphFrame, brightnessLevel: Int) {
        val ceiling = Phone3aGlyphProfile.driverBrightness(brightnessLevel)
        if (!opened) {
            check(service.register(packageName)) { "Registration rejected" }
            // Mark before opening so a partial failure still attempts cleanup.
            opened = true
            service.openSession()
        }
        val channels = frame.copyChannels()
        for (i in channels.indices) channels[i] = channels[i] * ceiling / Phone3aGlyphProfile.DRIVER_MAX
        service.setFrameColors(channels)
    }

    override fun clear() {
        if (!opened) return
        try { service.setFrameColors(IntArray(Phone3aGlyphProfile.CHANNEL_COUNT)) }
        finally {
            try { service.closeSession() } finally { opened = false }
        }
    }
}
