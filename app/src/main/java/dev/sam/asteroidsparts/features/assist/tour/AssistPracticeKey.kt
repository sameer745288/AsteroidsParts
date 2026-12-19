package dev.sam.asteroidsparts.features.assist.tour

import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.assist.AssistGesture
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureConfig
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureMatch
import dev.sam.asteroidsparts.features.assist.gesture.AssistGestureRecognizer
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyPress
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyTransition

/**
 * Touches on the illustrated key, timed by the real recognizer. Only the recognized gesture leaves
 * this class. The assignment below exists because unassigned gestures aren't reported; it never runs.
 */
internal class AssistPracticeKey(private val uptimeMillis: () -> Long) {
    private val recognizer = AssistGestureRecognizer(uptimeMillis)
    private var press: AssistKeyPress? = null

    val longPressMillis: Long

    init {
        val assigned = ActionSpec.Function(BuiltInFunction.RINGER_CYCLE)
        val config = AssistGestureConfig(enabled = true, single = assigned, double = assigned, long = assigned)
        longPressMillis = config.timing.longPressMillis
        recognizer.update(config, policyAllowsInput = true)
    }

    /** Ask again with [onDeadline] once this time has passed. */
    val deadline get() = recognizer.deadline

    fun down(): AssistGesture? {
        val down = AssistKeyPress(deviceId = 0, downTimeMillis = uptimeMillis())
        press = down
        return recognizer.onTransition(recognizer.generation, AssistKeyTransition.Down(down)).gesture()
    }

    fun up(): AssistGesture? {
        val held = press ?: return null
        press = null
        return recognizer.onTransition(recognizer.generation, AssistKeyTransition.Up(held, uptimeMillis())).gesture()
    }

    fun onDeadline(token: AssistGestureRecognizer.Deadline): AssistGesture? = recognizer.onDeadline(token).gesture()

    fun cancel() {
        press = null
        recognizer.cancel()
    }

    private fun AssistGestureMatch?.gesture() = this?.let { match ->
        AssistGesture.entries.first { it.press == match.gesture }
    }
}
