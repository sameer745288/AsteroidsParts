package dev.sam.asteroidsparts.features.glyph.volume

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import org.junit.Assert.*
import org.junit.Test

class VolumeStyleLifecycleTest {
    private class Harness {
        var now = 1000L
        var reading = MediaVolumeReading(4, 0, 15)
        var callback: ((MediaVolumeEvent) -> Unit)? = null
        var registrations = 0; var cleanups = 0
        val output = mutableListOf<Pair<GlyphFrame?, Long?>>()
        val source = object : MediaVolumeEventSource {
            override fun read() = reading
            override fun observe(onEvent: (MediaVolumeEvent) -> Unit): AutoCloseable {
                registrations++; callback = onEvent
                return AutoCloseable { cleanups++; callback = null }
            }
        }
        val monitor = VolumeIndicatorMonitor(source, { now }, { frame, expiry -> output += frame to expiry })
        fun start(style: VolumeIndicatorStyle = VolumeIndicatorStyle.FRACTIONAL_FILL) {
            monitor.update(true, true, style); monitor.start()
        }
        fun adjust(index: Int) { reading = reading.copy(current = index); callback!!(MediaVolumeEvent.ADJUSTMENT) }
    }

    @Test fun activeStyleSwitchImmediatelyRegeneratesWithoutExtendingExpiryOrRestartingObservation() {
        val h = Harness(); h.start(); h.adjust(5)
        val deadline = h.monitor.deadlineMs
        h.now = 1300; h.monitor.update(true, true, VolumeIndicatorStyle.ROUNDED_FILL)
        assertTrue(checkNotNull(h.output.last().first).sameChannels(h.reading.frame(VolumeIndicatorStyle.ROUNDED_FILL)))
        assertEquals(deadline, h.output.last().second); assertEquals(deadline, h.monitor.deadlineMs)
        assertEquals(1, h.registrations); assertEquals(0, h.cleanups)
        h.now = 1500; h.monitor.update(true, true, VolumeIndicatorStyle.FRACTIONAL_FILL)
        assertTrue(checkNotNull(h.output.last().first).sameChannels(h.reading.frame()))
        assertEquals(deadline, h.monitor.deadlineMs)
    }

    @Test fun identicalRoundedFramesStillExtendForGenuineEventsButNotForDuplicateReadings() {
        val h = Harness(); h.start(VolumeIndicatorStyle.ROUNDED_FILL); h.adjust(5)
        val first = h.output.last()
        h.now = 2000; h.adjust(6)
        assertTrue(checkNotNull(first.first).sameChannels(checkNotNull(h.output.last().first)))
        assertEquals(3500L, h.monitor.deadlineMs)
        h.now = 2300; h.adjust(6)
        assertEquals(2, h.output.size); assertEquals(3500L, h.monitor.deadlineMs)
    }

    @Test fun inactiveStyleChangesNeverIlluminateOrRegisterUnrequestedObservation() {
        val h = Harness()
        h.monitor.update(false, true, VolumeIndicatorStyle.ROUNDED_FILL)
        assertTrue(h.output.isEmpty()); assertEquals(0, h.registrations)
        h.start(); h.monitor.update(true, true, VolumeIndicatorStyle.ROUNDED_FILL)
        assertTrue(h.output.isEmpty()); assertNull(h.monitor.deadlineMs); assertEquals(1, h.registrations)
    }

    @Test fun styleSwitchAfterDeadlineExpiresCannotReviveTheRequestEvenIfTimerHasNotRun() {
        val h = Harness(); h.start(); h.adjust(5)
        h.now = 2500; h.monitor.update(true, true, VolumeIndicatorStyle.ROUNDED_FILL)
        assertNull(h.output.last().first); assertNull(h.monitor.deadlineMs)
        val count = h.output.size
        h.adjust(5); assertEquals(count, h.output.size)
        h.adjust(6); assertNotNull(h.output.last().first)
    }

    @Test fun styleSwitchWhileBlockedDisabledOrStoppedDoesNotRestoreOutput() {
        val h = Harness(); h.start(); h.adjust(5)
        h.monitor.update(true, false, VolumeIndicatorStyle.ROUNDED_FILL)
        val count = h.output.size
        h.monitor.update(true, false, VolumeIndicatorStyle.FRACTIONAL_FILL)
        assertEquals(count, h.output.size); assertNull(h.output.last().first)
        h.monitor.update(false, true, VolumeIndicatorStyle.ROUNDED_FILL)
        assertEquals(count, h.output.size)
        h.monitor.update(true, true, VolumeIndicatorStyle.ROUNDED_FILL)
        assertEquals(count, h.output.size)
        h.monitor.stop(); h.monitor.update(true, true, VolumeIndicatorStyle.FRACTIONAL_FILL)
        assertEquals(count, h.output.size)
    }

    @Test fun styleSwitchAtFullVolumeAvoidsPublishingAnIdenticalGeneratedFrame() {
        val h = Harness(); h.start(); h.adjust(15)
        h.now = 2000; h.monitor.update(true, true, VolumeIndicatorStyle.ROUNDED_FILL)
        assertEquals(1, h.output.size); assertEquals(2500L, h.monitor.deadlineMs)
    }

    @Test fun bothStylesReleaseAtZeroAndMuteAndPreserveOriginalTimeoutConstant() {
        assertEquals(1500L, VolumeIndicatorMonitor.DISPLAY_MS)
        for (style in VolumeIndicatorStyle.entries) {
            val h = Harness(); h.start(style); h.adjust(5); h.adjust(0)
            assertNull(h.output.last().first); assertNull(h.monitor.deadlineMs)
            h.adjust(5); h.reading = h.reading.copy(muted = true); h.callback!!(MediaVolumeEvent.ADJUSTMENT)
            assertNull(h.output.last().first); assertNull(h.monitor.deadlineMs)
        }
    }
}
