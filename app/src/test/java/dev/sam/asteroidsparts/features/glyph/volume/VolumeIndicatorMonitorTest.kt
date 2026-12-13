package dev.sam.asteroidsparts.features.glyph.volume

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import org.junit.Assert.*
import org.junit.Test

class VolumeIndicatorMonitorTest {
    private class Source : MediaVolumeEventSource {
        var value: MediaVolumeReading? = MediaVolumeReading(4, 0, 15)
        var callback: ((MediaVolumeEvent) -> Unit)? = null
        val callbacks = mutableListOf<(MediaVolumeEvent) -> Unit>()
        var opens = 0
        var closes = 0
        var failRead = false
        var failOpen = false
        var failClose = false
        override fun read(): MediaVolumeReading? {
            if (failRead) error("read")
            return value
        }
        override fun observe(onEvent: (MediaVolumeEvent) -> Unit): AutoCloseable {
            if (failOpen) error("register")
            opens++
            callback = onEvent
            callbacks += onEvent
            return AutoCloseable { closes++; callback = null; if (failClose) error("cleanup") }
        }
        fun event(value: MediaVolumeReading? = this.value, kind: MediaVolumeEvent = MediaVolumeEvent.ADJUSTMENT) {
            this.value = value
            callback?.invoke(kind)
        }
    }
    private class Harness {
        var now = 1000L
        val source = Source()
        val output = mutableListOf<Pair<GlyphFrame?, Long?>>()
        val logs = mutableListOf<String>()
        val monitor = VolumeIndicatorMonitor(source, { now }, { frame, expiry -> output += frame to expiry }, logs::add)
        fun settings(value: GlyphSettings, saving: Boolean = false) = monitor.update(
            value.volumeIndicatorEnabled, GlyphRuntimePolicy.evaluate(value, saving) is GlyphRuntimePolicy.Allowed)
        fun start() { settings(GlyphSettings(volumeIndicatorEnabled = true)); monitor.start() }
        fun adjust(index: Int, muted: Boolean = false) = source.event(MediaVolumeReading(index, 0, 15, muted))
    }

    @Test fun normalizesDifferentRealRangesWithoutAssumingFifteen() {
        assertEquals(0.5f, MediaVolumeReading(25, 0, 50).fraction!!, 0f)
        assertEquals(0.5f, MediaVolumeReading(7, 2, 12).fraction!!, 0f)
        assertEquals(1f, MediaVolumeReading(Int.MAX_VALUE, 0, Int.MAX_VALUE).fraction!!, 0f)
    }

    @Test fun minimumMaximumAndMuteAreExplicit() {
        assertTrue(MediaVolumeReading(2, 2, 50).frame().isOff())
        assertTrue(MediaVolumeReading(50, 2, 50, muted = true).frame().isOff())
        val max = MediaVolumeReading(50, 2, 50).frame().copyChannels()
        assertEquals((20..30).toList(), max.indices.filter { max[it] > 0 })
        assertTrue((20..30).all { max[it] == 4095 })
    }

    @Test fun invalidAndFixedRangesAreUnavailableAndSafe() {
        for (reading in listOf(MediaVolumeReading(0, 0, 0), MediaVolumeReading(3, 5, 2),
            MediaVolumeReading(3, -1, 10), MediaVolumeReading(3, 0, 10, fixed = true))) {
            assertNull(reading.fraction)
            assertTrue(reading.frame().isOff())
        }
    }

    @Test fun outOfRangeIndicesClampAndIntegerArithmeticCannotOverflow() {
        assertEquals(0f, MediaVolumeReading(Int.MIN_VALUE, 0, Int.MAX_VALUE).fraction!!, 0f)
        assertEquals(1f, MediaVolumeReading(Int.MAX_VALUE, 2, 12).fraction!!, 0f)
    }

    @Test fun intermediateFillHasUniformInteriorOneBoundaryAndExactZeroTail() {
        val frame = MediaVolumeReading(1, 0, 2).frame().copyChannels()
        assertTrue((20..24).all { frame[it] == 4095 })
        assertEquals(2048, frame[25])
        assertTrue(frame.indices.filter { it !in 20..25 }.all { frame[it] == 0 })
    }

    @Test fun increasingAndDecreasingVolumesExpandAndRetractOnlyRightStrip() {
        var previous = IntArray(36)
        for (index in 0..100) {
            val current = MediaVolumeReading(index, 0, 100).frame().copyChannels()
            assertTrue(current.indices.all { current[it] >= previous[it] })
            assertTrue(current.indices.filter { it !in 20..30 }.all { current[it] == 0 })
            assertTrue(current.count { it in 1..4094 } <= 1)
            previous = current
        }
        assertTrue(MediaVolumeReading(5, 0, 100).frame().copyChannels().sum() < previous.sum())
    }

    @Test fun initialRegistrationAndRepeatedStartNeverIlluminate() {
        val h = Harness(); h.start(); h.monitor.start()
        assertEquals(1, h.source.opens)
        assertTrue(h.output.isEmpty())
        assertNull(h.monitor.deadlineMs)
    }

    @Test fun volumePreferenceIsIndependentOfProgressAndMusic() {
        val h = Harness()
        h.settings(GlyphSettings(volumeIndicatorEnabled = true, progressEnabled = false, musicVisualizerEnabled = false))
        h.monitor.start(); h.adjust(5)
        assertFalse(h.output.last().first!!.isOff())
        h.settings(GlyphSettings(volumeIndicatorEnabled = false, progressEnabled = true, musicVisualizerEnabled = true))
        assertNull(h.output.last().first)
        assertFalse(h.monitor.registered)
    }

    @Test fun duplicateReadingsDoNotPublishOrExtendExpiry() {
        val h = Harness(); h.start(); h.adjust(5)
        h.now = 2000; repeat(100) { h.adjust(5) }
        assertEquals(1, h.output.size)
        assertEquals(2500L, h.monitor.deadlineMs)
        assertTrue(h.logs.any { it.startsWith("duplicate") })
    }

    @Test fun rapidAdjustmentsReplaceOneRequestAndExtendTheAbsoluteDeadline() {
        val h = Harness(); h.start()
        for (index in 5..12) { h.now += 50; h.adjust(index) }
        assertEquals(8, h.output.size)
        assertEquals(h.now + 1500, h.monitor.deadlineMs)
        assertEquals(1, h.source.opens)
        h.now = h.monitor.deadlineMs!! - 1; h.monitor.tick()
        assertNotNull(h.output.last().first)
        h.now++; h.monitor.tick()
        assertNull(h.output.last().first)
        assertNull(h.monitor.deadlineMs)
    }

    @Test fun muteAndZeroImmediatelyReleaseWithoutAnAllOffLease() {
        val h = Harness(); h.start(); h.adjust(6); h.adjust(0)
        assertNull(h.output.last().first); assertNull(h.monitor.deadlineMs)
        h.adjust(6); h.adjust(6, muted = true)
        assertNull(h.output.last().first); assertNull(h.monitor.deadlineMs)
        assertTrue(h.output.none { it.first?.isOff() == true })
    }

    @Test fun disableCleansUpAndReenableUsesFreshBaseline() {
        val h = Harness(); h.start(); h.adjust(5)
        h.monitor.update(false, true)
        assertEquals(1, h.source.closes); assertNull(h.output.last().first)
        h.source.value = MediaVolumeReading(10, 0, 15)
        val count = h.output.size
        h.monitor.update(true, true); h.adjust(10)
        assertEquals(count, h.output.size)
        h.adjust(11); assertNotNull(h.output.last().first)
    }

    @Test fun masterAndBatterySaverBlockAndDoNotReplayOnRestoration() {
        for (settings in listOf(GlyphSettings(enabled = false, volumeIndicatorEnabled = true),
            GlyphSettings(batterySaver = true, volumeIndicatorEnabled = true))) {
            val h = Harness(); h.start(); h.adjust(6)
            h.settings(settings, saving = true)
            assertNull(h.output.last().first); assertFalse(h.monitor.registered)
            h.source.value = MediaVolumeReading(8, 0, 15)
            h.settings(GlyphSettings(volumeIndicatorEnabled = true))
            val count = h.output.size
            h.adjust(8); assertEquals(count, h.output.size)
            h.adjust(9); assertNotNull(h.output.last().first)
        }
    }

    @Test fun blockedOrDisabledStartNeverRegisters() {
        val h = Harness(); h.monitor.start()
        assertEquals(0, h.source.opens)
        h.monitor.update(true, false)
        assertEquals(0, h.source.opens)
    }

    @Test fun listenerDisconnectReconnectAndCloseRejectOldCallbacks() {
        val h = Harness(); h.start(); h.adjust(5)
        val old = h.source.callbacks.single()
        h.monitor.stop(); val count = h.output.size
        old(MediaVolumeEvent.ADJUSTMENT); assertEquals(count, h.output.size)
        h.monitor.start(); assertEquals(2, h.source.opens)
        h.adjust(5); assertEquals(count, h.output.size)
        h.monitor.close(); h.monitor.close(); h.monitor.start()
        assertEquals(2, h.source.closes)
        assertFalse(h.monitor.registered)
    }

    @Test fun routeOrRangeChangeEstablishesBaselineRatherThanGeneratingAnAdjustment() {
        val h = Harness(); h.start(); h.adjust(5)
        h.source.event(MediaVolumeReading(12, 0, 30), MediaVolumeEvent.BASELINE)
        assertNull(h.output.last().first)
        val count = h.output.size
        h.source.event(MediaVolumeReading(12, 0, 30))
        assertEquals(count, h.output.size)
        h.source.event(MediaVolumeReading(13, 0, 30))
        assertNotNull(h.output.last().first)
        h.source.event(MediaVolumeReading(4, 1, 10))
        assertNull(h.output.last().first)
    }

    @Test fun unavailableReadOrFixedRouteReleasesAndRecoveryNeedsFreshAdjustment() {
        val h = Harness(); h.start(); h.adjust(5)
        h.source.event(MediaVolumeReading(5, 0, 15, fixed = true))
        assertNull(h.output.last().first)
        val count = h.output.size
        h.adjust(6); assertEquals(count, h.output.size)
        h.adjust(7); assertNotNull(h.output.last().first)
        h.source.failRead = true; h.source.event()
        assertNull(h.output.last().first)
        h.source.failRead = false; h.adjust(8)
        assertNull(h.output.last().first)
        h.adjust(9); assertNotNull(h.output.last().first)
    }

    @Test fun registrationFailureDoesNotLoopAndCanRetryOnExplicitToggle() {
        val h = Harness(); h.source.failOpen = true; h.start()
        assertFalse(h.monitor.registered); assertTrue(h.output.isEmpty())
        h.source.failOpen = false; h.monitor.update(false, true); h.monitor.update(true, true)
        assertTrue(h.monitor.registered)
    }

    @Test fun observerCleanupFailureStillInvalidatesCallbacksAndOutput() {
        val h = Harness(); h.start(); h.adjust(5)
        val old = h.source.callbacks.single()
        h.source.failClose = true; h.monitor.close()
        assertNull(h.output.last().first); assertFalse(h.monitor.registered)
        old(MediaVolumeEvent.ADJUSTMENT)
        assertNull(h.output.last().first)
    }

    @Test fun wakeReconciliationExpiresWithoutSynthesizingAnEvent() {
        val h = Harness(); h.start(); h.adjust(6)
        h.now = 10000; h.source.event(MediaVolumeReading(8, 0, 15), MediaVolumeEvent.RECONCILE)
        assertNull(h.output.last().first); assertNull(h.monitor.deadlineMs)
        h.adjust(8); assertNull(h.output.last().first)
        h.adjust(9); assertNotNull(h.output.last().first)
    }

    @Test fun backwardsClockClearsAndRequiresFreshAdjustment() {
        val h = Harness(); h.start(); h.adjust(6)
        h.now = 100; h.adjust(7)
        assertNull(h.output.last().first); assertNull(h.monitor.deadlineMs)
        h.now = 200; h.adjust(8)
        assertNotNull(h.output.last().first)
    }
}
