package dev.sam.asteroidsparts.features.glyph.charging

import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackCoordinator
import dev.sam.asteroidsparts.features.glyph.controller.GlyphPlaybackResult
import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal object GlyphChargingChecks {
    fun connectionEdges() {
        val tracker = ChargingConnectionTracker()
        check(tracker.update(true, 38, 100) == null) // sticky already plugged
        check(tracker.update(true, 39, 100) == null)
        check(tracker.update(false, 39, 100) == ChargingEvent.Disconnected)
        check(tracker.update(false, 39, 100) == null)
        check(tracker.update(true, 39, 100) == ChargingEvent.Connected(.39f))
        check(tracker.update(true, 40, 100) == null)
        check(tracker.update(false, 40, 100) == ChargingEvent.Disconnected)
        check(tracker.update(true, 80, 200) == ChargingEvent.Connected(.4f))
    }

    fun invalidBatteryReading() {
        for ((level, scale) in listOf(-1 to 100, 101 to 100, 0 to 0, 1 to -1)) {
            val tracker = ChargingConnectionTracker()
            check(tracker.update(false, 0, 100) == null)
            check(tracker.update(true, level, scale) == ChargingEvent.Connected(null))
            check(tracker.update(true, 50, 100) == null)
        }
    }

    fun actualPercentageAndDirections() {
        for (strip in GlyphStrip.entries) for (direction in GlyphFillDirection.entries) for (pct in 0..100) {
            val amount = pct / 100f
            val animation = chargingPattern(strip, direction, amount)
            check(animation.frameCount == 180)
            check(animation[0].copyChannels().all { it == 0 })
            val expected = GlyphGeneratedPatterns.indicatorLevel(strip, amount, direction).copyChannels()
            for (index in 119..179) check(animation[index].copyChannels().contentEquals(expected))
            for (index in 0..179) {
                val channels = animation[index].copyChannels()
                check(channels.indices.filter { it !in strip.channels }.all { channels[it] == 0 })
                check(channels.indices.all { channels[it] <= expected[it] })
            }
        }
    }

    fun busyEventDoesNotQueue() = runBlocking {
        withTimeout(5_000) {
            val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val coordinator = GlyphPlaybackCoordinator(policy)
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val preview = async { coordinator.play { started.complete(Unit); release.await() } }
            started.await()
            check(coordinator.tryPlay { error("Busy charging event ran") } == null)
            release.complete(Unit)
            check(preview.await() == GlyphPlaybackResult.Completed)
            check(coordinator.tryPlay { check(it == 3) } == GlyphPlaybackResult.Completed)
            policy.value = GlyphRuntimePolicy.Blocked.MASTER_DISABLED
            check(coordinator.tryPlay { error("Blocked charging event ran") } ==
                GlyphPlaybackResult.Blocked(GlyphRuntimePolicy.Blocked.MASTER_DISABLED))
        }
    }
}
