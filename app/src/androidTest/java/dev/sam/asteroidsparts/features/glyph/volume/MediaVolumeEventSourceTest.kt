package dev.sam.asteroidsparts.features.glyph.volume

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Reads/registers only. Never changes volume, grants listener access or publishes LEDs.
 * Optional owner-assisted window: -e volumeObservationMs 30000. The owner adjusts
 * local media volume; a genuine changed AudioManager reading must arrive via the adapter.
 */
@RunWith(AndroidJUnit4::class)
class MediaVolumeEventSourceTest {
    @Test fun readRegisterAndCleanupOnTarget() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val requested = InstrumentationRegistry.getArguments().getString("volumeObservationMs")
            ?.toLong()?.coerceIn(1000, 45000)
        val changed = CountDownLatch(1)
        val adjustments = AtomicInteger()
        var registration: AutoCloseable? = null
        var closed = false
        instrumentation.runOnMainSync {
            val source = AndroidMediaVolumeEventSource(context)
            val initial = source.read()
            assertNotNull(initial.fraction)
            assertTrue(initial.maximum > initial.minimum)
            assertTrue(initial.current in initial.minimum..initial.maximum)
            Log.i("GlyphVolumeTest", "Native baseline=$initial; no LED output or volume writes")
            registration = source.observe { event ->
                assertFalse("callback after cleanup", closed)
                val reading = source.read()
                if (event == MediaVolumeEvent.ADJUSTMENT && reading != initial) {
                    adjustments.incrementAndGet()
                    Log.i("GlyphVolumeTest", "Native adjustment=$reading event=$event")
                    changed.countDown()
                }
            }
            Log.i("GlyphVolumeTest", "OBSERVER_READY; adjust local media volume now if owner-assisted window requested")
        }
        try {
            if (requested != null) assertTrue("No changed native media-volume reading in owner-assisted window",
                changed.await(requested, TimeUnit.MILLISECONDS))
        } finally {
            instrumentation.runOnMainSync {
                registration?.close()
                registration?.close()
                closed = true
            }
        }
        instrumentation.waitForIdleSync()
        Log.i("GlyphVolumeTest", "Observer cleanup complete; genuine adjustment callbacks=${adjustments.get()}")
    }
}
