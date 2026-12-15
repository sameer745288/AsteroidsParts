package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import dev.sam.asteroidsparts.features.glyph.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.junit.Test
import java.io.IOException

class GlyphTransportRecoveryTest {
    private val saved = GlyphSettings(callEnabled = true, chargingEnabled = true, flipToGlyphEnabled = true,
        volumeIndicatorEnabled = true, batterySaver = true)

    @Test fun startupPermissionLossAndTeardown() {
        val active = mutableSetOf<Monitor>()
        var starts = 0
        val host = MonitorRegistry { id ->
            check(active.add(id))
            starts++
            AutoCloseable { check(active.remove(id)) }
        }
        host.reconcile(monitorPlan(null, true, true))
        host.reconcile(monitorPlan(saved, false, true))
        check(starts == 0)
        repeat(2) { host.reconcile(monitorPlan(saved, true, true)) }
        check(starts == 4)
        host.reconcile(monitorPlan(saved, true, false))
        check(active.size == 3 && Monitor.CALL !in active)
        host.reconcile(monitorPlan(saved.copy(enabled = false), true, true))
        check(active.isEmpty())
        host.reconcile(monitorPlan(saved, true, true))
        host.close()
        host.close()
        check(active.isEmpty() && starts == 8)
    }

    @Test fun resetReopensUnchangedRequestAfterRetryExhaustion() = runBlocking {
        withTimeout(10000) {
            val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val output = GlyphPlaybackCoordinator(policy)
            val events = Channel<String>(8)
            var attempts = 0
            val worker = launch {
                output.maintainPersistentOutput({ events.trySend("failed") }) {
                    check(it.first().source == GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS)
                    if (++attempts <= 4) throw IOException()
                    events.send("held")
                    try { awaitCancellation() } finally { events.trySend("cleared") }
                }
            }
            try {
                output.setPersistentFrame(GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS, GlyphFrame.uniform(99))
                repeat(4) { check(events.receive() == "failed") }
                output.invalidateTransport()
                check(events.receive() == "held")
                output.invalidateTransport()
                check(events.receive() == "cleared" && events.receive() == "held")
                policy.value = GlyphRuntimePolicy.evaluate(saved, false, true)
                check(events.receive() == "cleared")
                output.invalidateTransport()
                check(output.play { error("schedule") } is GlyphPlaybackResult.Blocked)
                policy.value = GlyphRuntimePolicy.evaluate(saved, true, false)
                output.invalidateTransport()
                check(output.play { error("power") } is GlyphPlaybackResult.Blocked)
                policy.value = GlyphRuntimePolicy.evaluate(saved, false, false)
                check(events.receive() == "held")
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun resetDropsMusicAndExpiresVolume() = runBlocking {
        withTimeout(3000) {
            var now = 0L
            val output = GlyphPlaybackCoordinator(MutableStateFlow(GlyphRuntimePolicy.Allowed(3)), nowMillis = { now })
            val frame = GlyphFrame.uniform(100)
            output.setPersistentFrame(GlyphPersistentSource.DIAGNOSTIC, frame)
            output.setPersistentFrame(GlyphPersistentSource.MUSIC_VISUALIZATION, frame)
            output.invalidateTransport()
            val events = Channel<GlyphPersistentSource>(4)
            val worker = launch {
                output.maintainPersistentOutput({ throw it }) {
                    events.send(it.first().source)
                    awaitCancellation()
                }
            }
            try {
                check(events.receive() == GlyphPersistentSource.DIAGNOSTIC)
                output.setPersistentFrame(GlyphPersistentSource.VOLUME_INDICATOR, frame, expiresAtMs = 5)
                check(events.receive() == GlyphPersistentSource.VOLUME_INDICATOR)
                now = 5
                output.invalidateTransport()
                check(events.receive() == GlyphPersistentSource.DIAGNOSTIC)
            } finally { worker.cancelAndJoin() }
        }
    }

    @Test fun failedMusicWaitsForFreshInputEvenWhenNextPulseIsIdentical() = runBlocking {
        withTimeout(3000) {
            val output = GlyphPlaybackCoordinator(MutableStateFlow(GlyphRuntimePolicy.Allowed(3)))
            val frame = GlyphFrame.uniform(100)
            val source = GlyphPersistentSource.MUSIC_VISUALIZATION
            val events = Channel<String>(4)
            val worker = launch {
                var first = true
                output.maintainPersistentOutput({ events.trySend("failed") }) {
                    check(it.first().source == source)
                    if (first) { first = false; throw IOException() }
                    events.send("fresh")
                    awaitCancellation()
                }
            }
            try {
                output.setPersistentFrame(source, frame)
                check(events.receive() == "failed")
                check(withTimeoutOrNull(400) { events.receive() } == null)
                output.setPersistentFrame(source, frame)
                check(events.receive() == "fresh")
            } finally { worker.cancelAndJoin() }
        }
    }
}
