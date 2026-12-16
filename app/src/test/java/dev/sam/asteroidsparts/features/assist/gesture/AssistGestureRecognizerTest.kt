package dev.sam.asteroidsparts.features.assist.gesture

import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class AssistGestureRecognizerTest {
    @Test fun defaultsRequireBothConfigurationAndPolicyAdmission() {
        val timeline = Timeline(open = false)
        timeline.tap(10, 40)
        timeline.recognizer.update(CONFIG, policyAllowsInput = false)
        timeline.tap(50, 80)
        timeline.recognizer.update(CONFIG.copy(enabled = false), policyAllowsInput = true)
        timeline.tap(90, 120)
        assertNull(timeline.recognizer.deadline)
        timeline.expect()
    }

    @Test fun noDoubleBindingDeliversSingleAtRelease() {
        val timeline = Timeline(CONFIG.copy(double = ActionSpec.None))
        timeline.down(10)
        timeline.expect()
        timeline.up(10, 509)
        assertNull(timeline.recognizer.deadline)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun pendingSingleFiresOnlyOnceAtItsDeadline() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val deadline = timeline.deadline()
        assertEquals(290L, deadline.uptimeMillis)
        timeline.expire(deadline, 289)
        assertSame(deadline, timeline.recognizer.deadline)
        timeline.expect()
        timeline.expire(deadline, 290)
        timeline.expire(deadline, 300)
        assertNull(timeline.recognizer.deadline)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun doubleUsesSecondDownBeforeDeadlineEvenWhenUpIsAfterIt() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val deadline = timeline.deadline()
        timeline.down(289)
        assertNull(timeline.recognizer.deadline)
        timeline.expire(deadline, 290)
        timeline.up(289, 350)
        timeline.expect(AssistPressGesture.DOUBLE to DOUBLE)
    }

    @Test fun exactDoubleBoundaryStartsNewSequenceInEitherCallbackOrder() {
        for (timeoutFirst in listOf(true, false)) {
            val timeline = Timeline()
            timeline.tap(10, 40)
            val deadline = timeline.deadline()
            if (timeoutFirst) timeline.expire(deadline, 290)
            timeline.down(290)
            if (!timeoutFirst) timeline.expire(deadline, 290)
            timeline.up(290, 310)
            timeline.expire(timeline.deadline(), 560)
            timeline.expect(AssistPressGesture.SINGLE to SINGLE, AssistPressGesture.SINGLE to SINGLE)
        }
    }

    @Test fun firstPressLongBoundaryIsInclusiveAndOnlyReleaseFires() {
        val timeline = Timeline()
        timeline.down(10)
        timeline.time = 510
        assertNull(timeline.recognizer.deadline)
        timeline.expect()
        timeline.up(10, 510)
        timeline.up(10, 510)
        timeline.expect(AssistPressGesture.LONG to LONG)
    }

    @Test fun secondPressOneMillisecondBelowLongThresholdIsDouble() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        timeline.tap(100, 599)
        timeline.expect(AssistPressGesture.DOUBLE to DOUBLE)
    }

    @Test fun secondHoldWinsOverBothShortPresses() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val deadline = timeline.deadline()
        timeline.down(100)
        timeline.expire(deadline, 290)
        timeline.up(100, 600)
        timeline.expect(AssistPressGesture.LONG to LONG)
    }

    @Test fun unassignedLongPressDoesNotBecomeSingleOrDouble() {
        val timeline = Timeline(CONFIG.copy(long = ActionSpec.None))
        timeline.tap(10, 510)
        timeline.tap(600, 640)
        timeline.tap(700, 1_200)
        assertNull(timeline.recognizer.deadline)
        timeline.expect()
    }

    @Test fun onlyDoubleAssignedRequiresNoSingleTimer() {
        val timeline = Timeline(CONFIG.copy(single = ActionSpec.None, long = ActionSpec.None))
        timeline.tap(10, 40)
        assertNull(timeline.recognizer.deadline)
        timeline.tap(290, 320)
        timeline.expect()
        timeline.tap(400, 450)
        assertNull(timeline.recognizer.deadline)
        timeline.expect(AssistPressGesture.DOUBLE to DOUBLE)
    }

    @Test fun tripleTapResolvesAsDoubleThenSingle() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        timeline.tap(80, 100)
        timeline.tap(120, 140)
        timeline.expire(timeline.deadline(), 390)
        timeline.expect(AssistPressGesture.DOUBLE to DOUBLE, AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun duplicateAndRepeatedDownsPreserveOriginalHold() {
        val timeline = Timeline()
        timeline.down(10)
        timeline.down(10, deliveredAt = 100)
        timeline.down(10, deliveredAt = 600, repeated = true)
        timeline.expect()
        timeline.up(10, 620)
        timeline.expect(AssistPressGesture.LONG to LONG)
    }

    @Test fun repeatedDownAfterCancellationCannotRestartHold() {
        val timeline = Timeline()
        timeline.down(10)
        timeline.time = 20
        timeline.recognizer.cancel()
        timeline.down(10, deliveredAt = 400, repeated = true)
        timeline.up(10, 600)
        timeline.expect()
    }

    @Test fun orphanUpAndUpForWrongDeviceOrDownTimeHaveNoEffect() {
        val timeline = Timeline(CONFIG.copy(double = ActionSpec.None))
        timeline.up(5, 10)
        timeline.down(20)
        timeline.up(20, 30, deviceId = 2)
        timeline.up(25, 40)
        timeline.up(20, 50)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun canceledUpDiscardsLongEvenWhenHeldPastThreshold() {
        val timeline = Timeline()
        timeline.down(10)
        timeline.up(10, 600, canceled = true)
        timeline.up(10, 610)
        assertNull(timeline.recognizer.deadline)
        timeline.expect()
    }

    @Test fun canceledSecondPressDoesNotResurrectFirstSingle() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val deadline = timeline.deadline()
        timeline.down(100)
        timeline.up(100, 130, canceled = true)
        timeline.expire(deadline, 290)
        timeline.expect()
    }

    @Test fun newDownReplacesAFirstPressWithMissingUp() {
        val timeline = Timeline(CONFIG.copy(double = ActionSpec.None))
        timeline.down(10)
        timeline.down(100)
        timeline.up(10, 110)
        timeline.up(100, 140)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun missingSecondUpDropsThePairAndNextDownStartsFresh() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val deadline = timeline.deadline()
        timeline.down(80)
        timeline.expire(deadline, 290)
        timeline.tap(300, 320)
        timeline.expire(timeline.deadline(), 570)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun staleHoldIsDiscardedAndExactMaximumHoldIsAccepted() {
        val timeline = Timeline()
        timeline.tap(10, 10_011)
        timeline.expect()
        timeline.tap(20_000, 30_000)
        timeline.expect(AssistPressGesture.LONG to LONG)
    }

    @Test fun outOfOrderMatchingUpCannotCompleteHeldPress() {
        val timeline = Timeline()
        timeline.down(100)
        timeline.up(100, 99, deliveredAt = 110)
        timeline.up(100, 700)
        timeline.expect()
    }

    @Test fun outOfOrderDownCancelsPendingPair() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val deadline = timeline.deadline()
        timeline.down(20, deliveredAt = 50)
        timeline.up(20, 60)
        timeline.expire(deadline, 290)
        timeline.expect()
    }

    @Test fun futureDatedAndLateTransitionsCannotFireActions() {
        val timeline = Timeline(CONFIG.copy(double = ActionSpec.None))
        timeline.down(100, deliveredAt = 99)
        timeline.up(100, 101)
        timeline.down(200, deliveredAt = 451)
        timeline.up(200, 460)
        timeline.down(500)
        timeline.up(500, 1_000, deliveredAt = 1_251)
        timeline.expect()
    }

    @Test fun deadlineDeliveryToleranceIsInclusive() {
        val within = Timeline()
        within.tap(10, 40)
        within.expire(within.deadline(), 540)
        within.expect(AssistPressGesture.SINGLE to SINGLE)

        val expired = Timeline()
        expired.tap(10, 40)
        expired.expire(expired.deadline(), 541)
        expired.expect()
        assertNull(expired.recognizer.deadline)
    }

    @Test fun newDownDoesNotDeliverAnExpiredPendingSingle() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        timeline.tap(541, 600)
        timeline.expect()
        timeline.expire(timeline.deadline(), 850)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun lateDownCannotPairAfterSingleHasResolved() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        timeline.expire(timeline.deadline(), 290)
        timeline.down(289, deliveredAt = 291)
        timeline.up(289, 320)
        assertNull(timeline.recognizer.deadline)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun timestampedSecondDownCanPairWhileSingleIsStillPending() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val deadline = timeline.deadline()
        timeline.down(289, deliveredAt = 291)
        timeline.expire(deadline, 292)
        timeline.up(289, 320)
        timeline.expect(AssistPressGesture.DOUBLE to DOUBLE)
    }

    @Test fun twoDevicesCannotFormADouble() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val first = timeline.deadline()
        timeline.down(100, deviceId = 2)
        timeline.up(100, 140, deviceId = 2)
        val replacement = timeline.deadline()
        timeline.expire(first, 290)
        timeline.expire(replacement, 390)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun configurationChangeFencesOldEventsAndDeadlines() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val oldDeadline = timeline.deadline()
        val oldGeneration = timeline.recognizer.generation
        timeline.time = 50
        val newConfig = CONFIG.copy(single = DOUBLE)
        timeline.recognizer.update(newConfig, policyAllowsInput = true)
        assertNull(timeline.recognizer.deadline)
        timeline.down(60, generation = oldGeneration)
        timeline.up(60, 80, generation = oldGeneration)
        timeline.tap(100, 120)
        timeline.expire(oldDeadline, 290)
        timeline.expire(timeline.deadline(), 370)
        timeline.expect(AssistPressGesture.SINGLE to DOUBLE)
    }

    @Test fun unchangedConfigPreservesPendingGestureAndGeneration() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val generation = timeline.recognizer.generation
        val deadline = timeline.deadline()
        timeline.recognizer.update(CONFIG.copy(), policyAllowsInput = true)
        assertEquals(generation, timeline.recognizer.generation)
        assertSame(deadline, timeline.recognizer.deadline)
        timeline.expire(deadline, 290)
        timeline.expect(AssistPressGesture.SINGLE to SINGLE)
    }

    @Test fun policyBlockCancelsHeldPressAcrossReenable() {
        val timeline = Timeline()
        timeline.down(10)
        val oldGeneration = timeline.recognizer.generation
        timeline.time = 50
        timeline.recognizer.update(CONFIG, policyAllowsInput = false)
        timeline.tap(60, 80)
        timeline.time = 90
        timeline.recognizer.update(CONFIG, policyAllowsInput = true)
        timeline.up(10, 600, generation = oldGeneration)
        timeline.up(10, 610)
        timeline.expect()
    }

    @Test fun explicitCancellationInvalidatesPendingAndPreviouslyDeliveredMatches() {
        val timeline = Timeline()
        timeline.tap(10, 510)
        timeline.expect(AssistPressGesture.LONG to LONG)
        val match = timeline.matches.single()
        timeline.tap(600, 650)
        val deadline = timeline.deadline()
        timeline.time = 700
        timeline.recognizer.cancel()
        assertNotEquals(match.generation, timeline.recognizer.generation)
        assertNull(timeline.recognizer.deadline)
        timeline.expire(deadline, 900)
        timeline.expect(AssistPressGesture.LONG to LONG)
    }

    @Test fun disabledMasterCancelsPendingSingleAndReenableDoesNotReplay() {
        val timeline = Timeline()
        timeline.tap(10, 40)
        val deadline = timeline.deadline()
        timeline.recognizer.update(CONFIG.copy(enabled = false), policyAllowsInput = true)
        timeline.recognizer.update(CONFIG, policyAllowsInput = true)
        timeline.expire(deadline, 290)
        timeline.expect()
    }

    @Test fun delayedDownFromBeforeCancellationCannotStartNewSequence() {
        val timeline = Timeline()
        timeline.time = 50
        timeline.recognizer.cancel()
        timeline.down(40, deliveredAt = 60)
        timeline.up(40, 600)
        timeline.expect()
    }

    @Test fun invalidTimingFailsAtConfigurationCreation() {
        assertThrows(IllegalArgumentException::class.java) { AssistGestureTiming(longPressMillis = 0) }
        assertThrows(IllegalArgumentException::class.java) { AssistGestureTiming(doublePressMillis = 0) }
        assertThrows(IllegalArgumentException::class.java) { AssistGestureTiming(maxHoldMillis = 499) }
        assertThrows(IllegalArgumentException::class.java) { AssistGestureTiming(maxDeliveryDelayMillis = -1) }
    }

    private class Timeline(config: AssistGestureConfig = CONFIG, open: Boolean = true) {
        var time = 0L
        val recognizer = AssistGestureRecognizer { time }
        val matches = mutableListOf<AssistGestureMatch>()

        init {
            if (open) recognizer.update(config, policyAllowsInput = true)
        }

        fun deadline() = checkNotNull(recognizer.deadline)

        fun down(
            at: Long,
            deliveredAt: Long = at,
            repeated: Boolean = false,
            deviceId: Int = 1,
            generation: Long = recognizer.generation,
        ) = send(AssistKeyTransition.Down(AssistKeyPress(deviceId, at), repeated), deliveredAt, generation)

        fun up(
            downAt: Long,
            at: Long,
            deliveredAt: Long = at,
            canceled: Boolean = false,
            deviceId: Int = 1,
            generation: Long = recognizer.generation,
        ) = send(AssistKeyTransition.Up(AssistKeyPress(deviceId, downAt), at, canceled), deliveredAt, generation)

        fun tap(downAt: Long, upAt: Long) {
            down(downAt)
            up(downAt, upAt)
        }

        fun expire(deadline: AssistGestureRecognizer.Deadline, at: Long) {
            advanceTo(at)
            recognizer.onDeadline(deadline)?.let(matches::add)
        }

        fun expect(vararg expected: Pair<AssistPressGesture, ActionSpec>) {
            assertEquals(expected.toList(), matches.map { it.gesture to it.action })
        }

        private fun send(transition: AssistKeyTransition, deliveredAt: Long, generation: Long) {
            advanceTo(deliveredAt)
            recognizer.onTransition(generation, transition)?.let(matches::add)
        }

        private fun advanceTo(at: Long) {
            require(at >= time) { "Test clock went backwards from $time to $at" }
            time = at
        }
    }

    private companion object {
        val SINGLE = ActionSpec.LaunchApp(LauncherComponent("dev.example", "dev.example.Main"))
        val DOUBLE = ActionSpec.Function(BuiltInFunction.MEDIA_PLAY_PAUSE)
        val LONG = ActionSpec.Function(BuiltInFunction.REAR_FLASHLIGHT)
        val CONFIG = AssistGestureConfig(enabled = true, single = SINGLE, double = DOUBLE, long = LONG)
    }
}
