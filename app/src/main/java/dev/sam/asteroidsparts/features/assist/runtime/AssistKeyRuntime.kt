package dev.sam.asteroidsparts.features.assist.runtime

import dev.sam.asteroidsparts.features.actions.ActionEnvironment
import dev.sam.asteroidsparts.features.actions.ActionResult
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.assist.data.AssistSettings
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureConfig
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureMatch
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureRecognizer
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureTiming
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyTransition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

internal enum class PocketReading { CLEAR, COVERED, TIMED_OUT, NO_SENSOR }

internal fun interface PocketSensor {
    /** Must return within a bounded time and release the sensor on cancellation. */
    suspend fun read(): PocketReading
}

internal sealed interface AssistOutcome {
    data class Dispatched(val result: ActionResult) : AssistOutcome
    /** Pocket detection is on and the sensor was covered or gave no answer in time. */
    data class PocketBlocked(val reading: PocketReading) : AssistOutcome
}

/**
 * Connects normalized key input to the shared action dispatcher.
 *
 * Every call and [parent] must use one serialized lane, the main thread on Android. Input
 * posted from another thread needs no generation tag: the recognizer rejects transitions
 * timestamped before its last cancellation.
 *
 * The host calls [refresh] on display, keyguard and user changes. State is also read on each
 * transition and immediately before an action, so a missed broadcast cannot admit stale work.
 */
internal class AssistKeyRuntime(
    parent: CoroutineScope,
    private val settings: Flow<AssistSettingsState>,
    private val environment: () -> ActionEnvironment,
    private val pocket: PocketSensor,
    private val execute: suspend (ActionSpec, stillCurrent: () -> Boolean) -> ActionResult,
    private val uptimeMillis: () -> Long,
    private val timing: AssistGestureTiming = AssistGestureTiming(),
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val vibrate: () -> Unit = {},
    private val onOutcome: (AssistGestureMatch, AssistOutcome) -> Unit = { _, _ -> },
) : AutoCloseable {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private val recognizer = AssistGestureRecognizer(uptimeMillis)
    private var saved: AssistSettings? = null
    private var device = environment()
    private var settingsJob: Job? = null
    private var timer: Job? = null
    private var armed: AssistGestureRecognizer.Deadline? = null
    private var pocketCheck: Deferred<PocketReading>? = null
    private var closed = false

    init { observeSettings() }

    fun refresh() {
        if (closed) return
        observeSettings()
        evaluate()
    }

    fun onTransition(transition: AssistKeyTransition) {
        if (closed) return
        refresh()
        val previousPress = recognizer.heldPress
        val previousCheck = pocketCheck
        val match = recognizer.onTransition(recognizer.generation, transition)
        val newPress = transition is AssistKeyTransition.Down &&
            previousPress != transition.press && recognizer.heldPress == transition.press
        if (newPress) {
            // A replacement down abandons a held press whose up was lost.
            if (previousPress != null) previousCheck?.cancel()
            pocketCheck = startPocketCheck()
        }
        armDeadline()
        // A down can only resolve the press before it, so use that press's reading.
        if (match != null) submit(match, if (newPress) previousCheck else pocketCheck)
    }

    /** For input loss, such as a removed device or a dead transport. */
    fun cancelInput() {
        recognizer.cancel()
        clearPocketCheck()
        armDeadline()
    }

    override fun close() {
        if (closed) return
        closed = true
        cancelInput()
        scope.cancel()
    }

    /** The settings flow ends after a read failure. Retry on the next event without polling. */
    private fun observeSettings() {
        if (settingsJob?.isCompleted == false) return
        settingsJob = scope.launch {
            settings.collect { state ->
                saved = (state as? AssistSettingsState.Ready)?.settings
                evaluate()
            }
        }
    }

    private fun evaluate() {
        val previous = device
        val current = environment()
        device = current
        // Waking keeps a press that began with the display off. Other edges drop it.
        val interrupted = previous.userAvailable != current.userAvailable ||
            previous.keyguardShowing != current.keyguardShowing ||
            (previous.displayInteractive && !current.displayInteractive)
        val previousGeneration = recognizer.generation
        if (interrupted) recognizer.cancel()

        val settings = saved
        recognizer.update(
            config = if (settings == null) AssistGestureConfig(timing = timing) else AssistGestureConfig(
                enabled = settings.enabled,
                single = settings.single,
                double = settings.double,
                long = settings.long,
                timing = timing,
            ),
            policyAllowsInput = inputAllowed(),
        )
        if (recognizer.generation != previousGeneration) clearPocketCheck()
        armDeadline()
    }

    private fun clearPocketCheck() {
        pocketCheck?.cancel()
        pocketCheck = null
    }

    private fun inputAllowed() = device.userAvailable &&
        (device.displayInteractive || saved?.screenOffAllowed == true)

    private fun startPocketCheck(): Deferred<PocketReading>? {
        val settings = saved ?: return null
        val exposed = !device.displayInteractive || device.keyguardShowing
        if (!settings.enabled || !settings.pocketDetection || !exposed || !inputAllowed()) return null
        return scope.async { pocket.read() }
    }

    private fun armDeadline() {
        val deadline = recognizer.deadline
        if (deadline === armed) return
        timer?.cancel()
        armed = deadline
        timer = if (deadline == null) null else scope.launch {
            while (recognizer.deadline === deadline) {
                sleep((deadline.uptimeMillis - uptimeMillis()).coerceAtLeast(1))
                evaluate()
                val match = recognizer.onDeadline(deadline)
                if (match != null) submit(match, pocketCheck)
            }
            armDeadline()
        }
    }

    private fun submit(match: AssistGestureMatch, check: Deferred<PocketReading>?) {
        scope.launch {
            val reading = check?.await()
            val outcome = if (reading == PocketReading.COVERED || reading == PocketReading.TIMED_OUT) {
                AssistOutcome.PocketBlocked(reading)
            } else {
                AssistOutcome.Dispatched(execute(match.action) { isCurrent(match) })
            }
            // Only for work the phone accepted. Refused, canceled and unchanged presses stay quiet.
            if (outcome == AssistOutcome.Dispatched(ActionResult.Requested) && saved?.hapticFeedback == true) vibrate()
            onOutcome(match, outcome)
        }
    }

    private fun isCurrent(match: AssistGestureMatch): Boolean {
        if (closed) return false
        evaluate()
        return match.generation == recognizer.generation
    }
}
