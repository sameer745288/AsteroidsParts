package dev.sam.asteroidsparts.features.assist.runtime

import dev.sam.asteroidsparts.features.actions.ActionEnvironment
import dev.sam.asteroidsparts.features.actions.ActionRefusal
import dev.sam.asteroidsparts.features.actions.ActionResult
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.assist.data.AssistSettings
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyPress
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyTransition
import dev.sam.asteroidsparts.features.assist.gesture.AssistPressGesture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistKeyRuntimeTest {
    @Test fun eachGestureRunsOnlyItsSavedAction() {
        val host = Host()
        host.tap()
        host.advance(250)
        host.tap()
        host.advance(50)
        host.tap()
        host.advance(300)
        host.tap(hold = 600)
        host.advance(1_000)
        assertEquals(listOf(FLASH, MEDIA, GLYPH), host.executed)
        assertEquals(listOf(AssistPressGesture.SINGLE, AssistPressGesture.DOUBLE, AssistPressGesture.LONG),
            host.outcomes.map { it.first })
    }

    @Test fun loadingUnavailableAndDisabledSettingsIgnoreInput() {
        for (state in listOf(AssistSettingsState.Loading, AssistSettingsState.Unavailable,
            AssistSettingsState.Ready(SAVED.copy(enabled = false)))) {
            val host = Host(MutableStateFlow(state))
            host.tap()
            host.advance(500)
            assertTrue(host.executed.isEmpty())
            assertEquals(0, host.pocketReads)
        }
    }

    @Test fun settingsChangeDropsPendingSingleAndUsesTheNewAssignmentNext() {
        val host = Host()
        host.tap()
        host.settings.value = AssistSettingsState.Ready(SAVED.copy(single = MEDIA))
        host.advance(500)
        assertTrue(host.executed.isEmpty())
        host.tap()
        host.advance(250)
        assertEquals(listOf(MEDIA), host.executed)
    }

    @Test fun sleepLockUnlockAndUserChangesDropPendingWork() {
        for ((before, after) in listOf(
            AWAKE to ASLEEP, AWAKE to LOCKED, LOCKED to AWAKE, AWAKE to AWAKE.copy(userAvailable = false),
        )) {
            for (broadcast in listOf(true, false)) {
                val host = Host(device = before)
                host.tap()
                host.device = after
                if (broadcast) host.runtime.refresh()
                host.advance(500)
                assertTrue("$before to $after", host.executed.isEmpty())
            }
        }
    }

    @Test fun wakingTheDisplayKeepsAPressThatStartedWhileItWasOff() {
        val host = Host(device = ASLEEP)
        host.down()
        host.device = LOCKED
        host.runtime.refresh()
        host.advance(40)
        host.up()
        host.advance(250)
        assertEquals(listOf(FLASH), host.executed)
    }

    @Test fun screenOffOptionBlocksInputOnlyWhileTheDisplayIsOff() {
        val host = Host(device = ASLEEP, saved = SAVED.copy(screenOffAllowed = false))
        host.tap()
        host.advance(500)
        // A press begun asleep cannot finish after waking.
        host.down()
        host.device = LOCKED
        host.runtime.refresh()
        host.advance(40)
        host.up()
        host.advance(500)
        assertTrue(host.executed.isEmpty())
        assertEquals(0, host.pocketReads)
        host.tap()
        host.advance(250)
        assertEquals(listOf(FLASH), host.executed)
    }

    @Test fun coveredOrSilentSensorBlocksLockedAndSleepingPresses() {
        for (device in listOf(LOCKED, ASLEEP)) {
            for (reading in listOf(PocketReading.COVERED, PocketReading.TIMED_OUT)) {
                val host = Host(device = device)
                host.reading = CompletableDeferred(reading)
                host.tap()
                host.advance(250)
                assertTrue(host.executed.isEmpty())
                assertEquals(AssistOutcome.PocketBlocked(reading), host.outcomes.single().second)
            }
        }
    }

    @Test fun clearOrMissingSensorAllowsAndUnlockedUseNeverReadsIt() {
        for (reading in listOf(PocketReading.CLEAR, PocketReading.NO_SENSOR)) {
            val host = Host(device = LOCKED)
            host.reading = CompletableDeferred(reading)
            host.tap()
            host.advance(250)
            assertEquals(listOf(FLASH), host.executed)
            assertEquals(1, host.pocketReads)
        }
        for (host in listOf(Host(), Host(device = LOCKED, saved = SAVED.copy(pocketDetection = false)))) {
            host.reading = CompletableDeferred(PocketReading.COVERED)
            host.tap()
            host.advance(250)
            assertEquals(listOf(FLASH), host.executed)
            assertEquals(0, host.pocketReads)
        }
    }

    @Test fun lateSensorResultCannotRunAnActionAfterUnlock() {
        val host = Host(device = LOCKED)
        host.reading = CompletableDeferred()
        host.tap()
        host.advance(250)
        host.device = AWAKE
        host.reading.complete(PocketReading.CLEAR)
        assertTrue(host.executed.isEmpty())
        assertEquals(STALE, host.outcomes.single().second)
    }

    @Test fun pressAtTheDoubleDeadlineKeepsThePreviousPressReading() {
        val host = Host(device = LOCKED)
        host.tap()
        host.reading = CompletableDeferred(PocketReading.COVERED)
        // Deliver the down before the timer callback for the same instant.
        host.now += 250
        host.down()
        assertEquals(listOf(FLASH), host.executed)
        host.advance(40)
        host.up()
        host.advance(250)
        assertEquals(listOf(FLASH), host.executed)
        assertEquals(AssistOutcome.PocketBlocked(PocketReading.COVERED), host.outcomes.last().second)
    }

    @Test fun ignoredDownDoesNotReplaceTheAcceptedPressPocketReading() {
        val host = Host(device = LOCKED)
        host.reading = CompletableDeferred(PocketReading.COVERED)
        host.down()
        host.reading = CompletableDeferred(PocketReading.CLEAR)
        host.resendDown()
        host.advance(40)
        host.up()
        host.advance(250)
        assertEquals(1, host.pocketReads)
        assertTrue(host.executed.isEmpty())
        assertEquals(AssistOutcome.PocketBlocked(PocketReading.COVERED), host.outcomes.single().second)
    }

    @Test fun settingsChangeAndInputLossReleaseAnInProgressPocketRead() {
        for (settingsChange in listOf(true, false)) {
            val host = Host(device = LOCKED)
            host.reading = CompletableDeferred()
            host.down()
            assertTrue(host.pocketReadActive)
            if (settingsChange) {
                host.settings.value = AssistSettingsState.Ready(SAVED.copy(enabled = false))
            } else {
                host.runtime.cancelInput()
            }
            assertFalse(host.pocketReadActive)
            host.up()
            host.advance(500)
            assertTrue(host.executed.isEmpty())
        }
    }

    @Test fun onlyAnAcceptedActionVibratesAndOnlyOnce() {
        for ((result, expected) in listOf(
            ActionResult.Requested to 1, ActionResult.AlreadySet to 0, ActionResult.Failed to 0,
            ActionResult.Refused(ActionRefusal.KEYGUARD) to 0, ActionResult.Refused(ActionRefusal.DO_NOT_DISTURB) to 0,
        )) {
            val host = Host()
            host.result = result
            host.tap()
            host.advance(500)
            assertEquals("$result", expected, host.vibrations)
        }
        val pair = Host()
        pair.tap()
        pair.advance(50)
        pair.tap()
        pair.advance(500)
        assertEquals(1, pair.vibrations)
    }

    @Test fun hapticsStayOffWhenDisabledBlockedOrUnassigned() {
        val off = Host(saved = SAVED.copy(hapticFeedback = false))
        val covered = Host(device = LOCKED).apply { reading = CompletableDeferred(PocketReading.COVERED) }
        val unassigned = Host(saved = SAVED.copy(single = ActionSpec.None))
        for (host in listOf(off, covered, unassigned)) {
            host.tap()
            host.advance(500)
            assertEquals(0, host.vibrations)
        }
        assertEquals(listOf(FLASH), off.executed)
    }

    @Test fun rapidCyclePressesEachRunOnceWithoutADoubleAssignment() {
        val host = Host(saved = SAVED.copy(single = CYCLE, double = ActionSpec.None))
        repeat(5) {
            host.tap()
            // Hardware repeats and a duplicated release change nothing.
            host.resendDown()
            host.up()
            host.advance(60)
        }
        assertEquals(List(5) { CYCLE }, host.executed)
        assertEquals(5, host.vibrations)
    }

    @Test fun settingsAreReadAgainAfterAFailureOnTheNextEvent() {
        var reads = 0
        val source = flow {
            emit(AssistSettingsState.Loading)
            if (++reads == 1) emit(AssistSettingsState.Unavailable)
            else MutableStateFlow(AssistSettingsState.Ready(SAVED)).collect { emit(it) }
        }
        val host = Host(source = source)
        assertEquals(1, reads)
        host.tap()
        host.advance(250)
        assertEquals(2, reads)
        assertEquals(listOf(FLASH), host.executed)
    }

    @Test fun lostInputAndCloseDropPendingWorkAndCloseStopsCollection() {
        val lost = Host()
        lost.tap()
        lost.runtime.cancelInput()
        lost.advance(500)
        assertTrue(lost.executed.isEmpty())

        val closed = Host()
        closed.tap()
        closed.runtime.close()
        closed.runtime.close()
        closed.advance(500)
        closed.tap()
        closed.advance(500)
        assertTrue(closed.executed.isEmpty())
        assertEquals(0, closed.settings.subscriptionCount.value)
        assertTrue(closed.parent.children.none())
    }

    private class Host(
        val settings: MutableStateFlow<AssistSettingsState> = MutableStateFlow(AssistSettingsState.Ready(SAVED)),
        var device: ActionEnvironment = AWAKE,
        saved: AssistSettings? = null,
        source: Flow<AssistSettingsState>? = null,
    ) {
        init {
            if (saved != null) settings.value = AssistSettingsState.Ready(saved)
        }

        var now = 1_000L
        val parent = Job()
        val executed = mutableListOf<ActionSpec>()
        val outcomes = mutableListOf<Pair<AssistPressGesture, AssistOutcome>>()
        var reading = CompletableDeferred(PocketReading.CLEAR)
        var pocketReads = 0
        var vibrations = 0
        var result: ActionResult = ActionResult.Requested
        var pocketReadActive = false
        private val sleepers = mutableListOf<Pair<Long, CompletableDeferred<Unit>>>()
        private var press = AssistKeyPress(1, 0)

        val runtime = AssistKeyRuntime(
            parent = CoroutineScope(parent + Dispatchers.Unconfined),
            settings = source ?: settings,
            environment = { device },
            pocket = {
                pocketReads++
                pocketReadActive = true
                try {
                    reading.await()
                } finally {
                    pocketReadActive = false
                }
            },
            execute = { action, stillCurrent ->
                if (stillCurrent()) {
                    executed += action
                    result
                } else ActionResult.Refused(ActionRefusal.STALE_REQUEST)
            },
            uptimeMillis = { now },
            sleep = { millis ->
                val wake = CompletableDeferred<Unit>()
                sleepers += (now + millis) to wake
                wake.await()
            },
            vibrate = { vibrations++ },
            onOutcome = { match, outcome -> outcomes += match.gesture to outcome },
        )

        fun down() {
            press = AssistKeyPress(1, now)
            resendDown()
        }

        fun resendDown() = runtime.onTransition(AssistKeyTransition.Down(press))

        fun up() = runtime.onTransition(AssistKeyTransition.Up(press, now))

        fun tap(hold: Long = 40) {
            down()
            advance(hold)
            up()
        }

        fun advance(millis: Long) {
            val end = now + millis
            while (true) {
                val next = sleepers.filter { it.first <= end }.minByOrNull { it.first } ?: break
                sleepers -= next
                now = maxOf(now, next.first)
                next.second.complete(Unit)
            }
            now = end
        }
    }

    private companion object {
        val FLASH = ActionSpec.Function(BuiltInFunction.REAR_FLASHLIGHT)
        val MEDIA = ActionSpec.Function(BuiltInFunction.MEDIA_PLAY_PAUSE)
        val GLYPH = ActionSpec.Function(BuiltInFunction.GLYPH_TORCH)
        val CYCLE = ActionSpec.Function(BuiltInFunction.RINGER_CYCLE)
        val SAVED = AssistSettings(enabled = true, single = FLASH, double = MEDIA, long = GLYPH)
        val AWAKE = ActionEnvironment(
            userAvailable = true, displayInteractive = true, keyguardShowing = false, foregroundLaunchAllowed = false,
        )
        val LOCKED = AWAKE.copy(keyguardShowing = true)
        val ASLEEP = LOCKED.copy(displayInteractive = false)
        val STALE = AssistOutcome.Dispatched(ActionResult.Refused(ActionRefusal.STALE_REQUEST))
    }
}
