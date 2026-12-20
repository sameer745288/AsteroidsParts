package dev.sam.asteroidsparts.features.glyph.hardware

import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class GlyphSessionOwnerTest {
    private val writes = mutableListOf<String>()
    private var refuse = false
    private val owner = GlyphSessionOwner({ AutoCloseable {} }) {
        Phone3aGlyphHardware(GlyphNodeWriter { path, payload ->
            if (refuse) throw IOException()
            writes.add("${path.fileName}=$payload")
        }) { 0L }
    }
    private val a = Any()
    private val b = Any()
    private val channels = IntArray(36) { it * 117 }

    private class GuardedDevice {
        val events = mutableListOf<String>()
        var denied = false
        var initError = false
        var clearError = false
        var closeError = false
        private var held = false
        val session = GlyphSessionOwner(openGuard = {
            check(!held)
            events.add("open")
            if (denied) throw SecurityException()
            held = true
            AutoCloseable {
                check(held)
                events.add("close")
                held = false
                if (closeError) throw IOException()
            }
        }) {
            check(held)
            if (initError) throw IOException()
            object : GlyphHardware {
                override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                    check(held)
                    events.add("frame")
                }
                override fun clear() {
                    check(held)
                    events.add("zero")
                    if (clearError) throw IOException()
                }
            }
        }
    }

    @Test fun missingGuardPreventsAllDriverAccess() {
        val device = GuardedDevice()
        device.denied = true
        check(!device.session.acquire(a) && !device.session.recoverIdle())
        check(!device.session.render(a, channels, 1))
        check(device.events == listOf("open", "open"))
        device.denied = false
        check(device.session.recoverIdle())
        check(device.events.takeLast(3) == listOf("open", "zero", "close"))
    }

    @Test fun oneGuardSpansWritesAndInvalidationEvenWithStaleClients() {
        val device = GuardedDevice()
        with(device.session) {
            check(acquire(a) && !acquire(b))
            check(render(a, channels, 1) && render(a, channels, 2))
            check(!release(b) && !recoverIdle())
            check(invalidate() && !release(a))
            check(acquire(b) && !release(a) && !recoverIdle())
            check(release(b) && recoverIdle())
        }
        check(device.events == listOf("open", "zero", "frame", "frame", "zero", "close",
            "open", "zero", "close"))
    }

    @Test fun failedBlankStillClosesGuardAndDemandsColdRecovery() {
        val device = GuardedDevice()
        check(device.session.acquire(a))
        device.clearError = true
        check(!device.session.release(a) && !device.session.acquire(b))
        check(device.events == listOf("open", "zero", "zero", "close", "open", "zero", "close"))
        device.clearError = false
        check(device.session.acquire(b) && device.session.release(b))
        check(device.events.takeLast(4) == listOf("open", "zero", "zero", "close"))
    }

    @Test fun uncertainCloseAndFactoryFailureCannotSkipColdClear() {
        val device = GuardedDevice()
        check(device.session.acquire(a))
        device.closeError = true
        check(!device.session.release(a))
        device.closeError = false
        check(device.session.recoverIdle())
        check(device.events.takeLast(3) == listOf("open", "zero", "close"))
        device.initError = true
        check(!device.session.acquire(b))
        check(device.events.takeLast(2) == listOf("open", "close"))
        device.initError = false
        check(device.session.acquire(b) && device.session.release(b))
        check(device.events.takeLast(4) == listOf("open", "zero", "zero", "close"))
    }

    @Test fun capabilityIsFailClosed() {
        fun available(device: String = "Asteroids", model: String = "A059", primary: Boolean = true,
            image: Boolean = true, peer: Boolean = true, enabled: Boolean = true) =
            GlyphContract.supported(device, model, primary, image, peer, enabled)
        check(available() && available(model = "A059P"))
        check(!available(model = "A059PX") && !available(model = ""))
        check(!available("other") && !available(model = "other") && !available(primary = false))
        check(!available(image = false) && !available(peer = false) && !available(enabled = false))
    }

    @Test fun coldReplacementClearsOnceAndLeavesNewerLeaseAlone() {
        check(owner.recoverIdle())
        check(writes.last() == "frame_brightness=" + List(36) { 0 }.joinToString(" "))
        check(owner.recoverIdle() && writes.size == 2)
        check(owner.acquire(b) && owner.render(b, channels, 8))
        val activeWrites = writes.toList()
        check(!owner.recoverIdle() && writes == activeWrites)
        check(owner.release(b))
    }

    @Test fun failedIdleClearStaysClosedUntilRecovery() {
        check(owner.acquire(a))
        refuse = true
        check(!owner.release(a) && !owner.recoverIdle() && !owner.acquire(b))
        refuse = false
        check(owner.recoverIdle() && owner.acquire(b))
    }

    @Test fun uncertainReleaseSurvivesRepeatedCleanup() {
        val lease = object : GlyphLease {
            override fun acquire() = true
            override fun frame(channels: IntArray, level: Int) = true
            override fun release(): Boolean = throw IOException("writer died")
        }
        val client = RemoteGlyphHardware(lease) { true }
        client.render(GlyphFrame.of(channels), 1)
        check(runCatching { client.clear() }.exceptionOrNull() is IOException)
        client.clear()
        check(client.cleanupUnconfirmed)
    }

    @Test fun immediateHandoffReassertsModeAfterIdleReset() {
        check(owner.acquire(a) && owner.render(a, channels, 3))
        check(owner.release(a))
        val afterClear = writes.size
        check(owner.acquire(b) && owner.render(b, channels, 3))
        check(writes[afterClear] == "operating_mode=1")
        check(writes.size == afterClear + 2)
    }

    @Test fun exclusiveAndValidated() {
        check(owner.acquire(a) && !owner.acquire(b) && !owner.release(b))
        check(!owner.render(b, channels, 1))
        check(!owner.render(a, channels, 0) && !owner.render(a, channels, 9))
        check(!owner.render(a, IntArray(35), 1))
        check(!owner.render(a, IntArray(36) { 4096 }, 1))
        check(writes.size == 2)
        check(owner.release(a) && owner.acquire(b))
        check(!owner.render(a, channels, 1))
    }

    @Test fun scaleOnceAndSuppressOnlyIdenticalOutput() {
        check(owner.acquire(a))
        check(owner.render(a, channels, 3))
        check(owner.render(a, channels.copyOf(), 3))
        check(writes.size == 3 && writes.first() == "operating_mode=1")
        check(writes.last() == "frame_brightness=" + channels.joinToString(" ") { (it * 93 / 4095).toString() })
        check(owner.render(a, channels, 8))
        check(writes.last().endsWith(" 255"))
        check(owner.release(a))
        check(writes.last() == "frame_brightness=" + List(36) { 0 }.joinToString(" "))
    }

    @Test fun resetRevokesOldTokenAndReplaysEqualFrame() {
        check(owner.acquire(a) && owner.render(a, channels, 8))
        val payload = writes.last()
        check(owner.invalidate() && !owner.render(a, channels, 8))
        check(owner.acquire(b) && owner.render(b, channels, 8))
        check(writes.count { it == payload } == 2)
    }

    @Test fun cleanupFaultBlocksHandoffUntilBlankSucceeds() {
        refuse = true
        check(!owner.acquire(a))
        refuse = false
        check(owner.acquire(a))
        refuse = true
        check(!owner.render(a, channels, 1))
        check(!owner.release(a) && !owner.acquire(b))
        refuse = false
        check(owner.acquire(b) && owner.render(b, channels, 1))
        check(writes.count { it == "operating_mode=1" } == 2)
    }

    @Test fun blockedWriteCompletesBeforeCleanup() {
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val events = mutableListOf<String>()
        val device = GlyphSessionOwner({ AutoCloseable { events.add("close") } }) {
            object : GlyphHardware {
                override fun render(frame: GlyphFrame, brightnessLevel: Int) {
                    entered.countDown()
                    check(resume.await(5, TimeUnit.SECONDS))
                    events.add("write")
                }
                override fun clear() { events.add("off") }
            }
        }
        check(device.acquire(a))
        val writer = thread { device.render(a, channels, 1) }
        check(entered.await(5, TimeUnit.SECONDS))
        val death = thread { device.release(a) }
        resume.countDown()
        writer.join(5000)
        death.join(5000)
        check(events == listOf("off", "write", "off", "close") && device.acquire(b))
        check(device.release(b))
    }

    private class Lease : GlyphLease {
        var onAcquire: () -> Boolean = { true }
        var releases = 0
        var frames = 0
        override fun acquire() = onAcquire()
        override fun frame(channels: IntArray, level: Int): Boolean {
            check(channels.size == 36 && channels.last() == 4095 && level == 3)
            frames++
            return true
        }
        override fun release(): Boolean { releases++; return true }
    }

    @Test fun rawFramesAndSingleCleanup() {
        val lease = Lease()
        val client = RemoteGlyphHardware(lease) { true }
        client.render(GlyphFrame.of(channels), 3)
        client.clear()
        client.clear()
        check(lease.frames == 1 && lease.releases == 1)
    }

    @Test fun permissionLostDuringAcquisition() {
        var allowed = true
        val lease = Lease().apply { onAcquire = { allowed = false; true } }
        val client = RemoteGlyphHardware(lease) { allowed }
        check(runCatching { client.render(GlyphFrame.of(channels), 3) }.exceptionOrNull() is IOException)
        client.clear()
        check(lease.frames == 0 && lease.releases == 1)
    }

    @Test fun refusedAndUncertainTransactionsAreDistinct() {
        for (uncertain in listOf(true, false)) {
            val lease = Lease().apply { onAcquire = { if (uncertain) throw IOException() else false } }
            val client = RemoteGlyphHardware(lease) { true }
            repeat(2) { check(runCatching { client.render(GlyphFrame.of(channels), 3) }.isFailure) }
            client.clear()
            check(lease.frames == 0 && lease.releases == if (uncertain) 1 else 0)
        }
    }

    @Test fun volumeDeadlineCheckedAfterSlowAcquire() {
        var now = 1L
        val lease = Lease().apply { onAcquire = { now = 5; true } }
        val client = RemoteGlyphHardware(lease) { true }
        check(!client.renderIfCurrent(GlyphFrame.of(channels), 3) { now < 5 })
        client.clear()
        check(lease.frames == 0 && lease.releases == 1)
    }
}
