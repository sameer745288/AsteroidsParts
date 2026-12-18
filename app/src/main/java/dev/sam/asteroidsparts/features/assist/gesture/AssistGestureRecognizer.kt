package dev.sam.asteroidsparts.features.assist.gesture

import dev.sam.asteroidsparts.features.actions.ActionSpec

internal enum class AssistPressGesture { SINGLE, DOUBLE, LONG }

internal data class AssistGestureTiming(
    val longPressMillis: Long = 500,
    val doublePressMillis: Long = 250,
    val maxHoldMillis: Long = 10_000,
    val maxDeliveryDelayMillis: Long = 250,
) {
    init {
        require(longPressMillis > 0 && maxHoldMillis >= longPressMillis)
        require(doublePressMillis > 0 && maxDeliveryDelayMillis >= 0)
    }
}

internal data class AssistGestureConfig(
    val enabled: Boolean = false,
    val single: ActionSpec = ActionSpec.None,
    val double: ActionSpec = ActionSpec.None,
    val long: ActionSpec = ActionSpec.None,
    val timing: AssistGestureTiming = AssistGestureTiming(),
)

internal data class AssistGestureMatch(
    val gesture: AssistPressGesture,
    val action: ActionSpec,
    val generation: Long,
)

/**
 * Call from one serialized lane. The clock and transitions use monotonic uptime milliseconds.
 * Capture [generation] when accepting an input for delivery. Carry it with the event, and
 * recheck the returned match's generation before any deferred dispatch.
 *
 * An up at or above the long threshold emits LONG on release. A second down strictly before
 * the double deadline can pair with the first release. At the deadline the first single wins
 * and the new down starts a separate gesture. A held second press counts only as LONG.
 * After a single resolves, a delayed down from before its deadline cannot reopen that pair.
 *
 * Only a pending single action needs a wakeup from the caller's scheduler. Schedule the
 * current [deadline] on this same lane and pass that exact token to [onDeadline]. Timeouts
 * and transitions delivered too late are discarded. Held presses need no timer.
 */
internal class AssistGestureRecognizer(private val uptimeMillis: () -> Long) {
    class Deadline internal constructor(val uptimeMillis: Long)

    private sealed interface Sequence {
        data object Idle : Sequence
        data class Held(val press: AssistKeyPress, val second: Boolean) : Sequence
        data class AwaitingSecond(
            val deviceId: Int,
            val expiresAtMillis: Long,
            val singleDeadline: Deadline?,
        ) : Sequence
    }

    private var config = AssistGestureConfig()
    private var policyAllowsInput = false
    private var sequence: Sequence = Sequence.Idle
    private var lastEventTimeMillis = 0L
    private var lastDownTimeMillis = -1L

    var generation: Long = 0
        private set

    val deadline: Deadline?
        get() = (sequence as? Sequence.AwaitingSecond)?.singleDeadline

    val heldPress: AssistKeyPress?
        get() = (sequence as? Sequence.Held)?.press

    fun update(config: AssistGestureConfig, policyAllowsInput: Boolean) {
        if (this.config == config && this.policyAllowsInput == policyAllowsInput) return
        this.config = config
        this.policyAllowsInput = policyAllowsInput
        cancel()
    }

    /** Also used for input loss, device changes and runtime teardown. */
    fun cancel() {
        sequence = Sequence.Idle
        lastEventTimeMillis = maxOf(lastEventTimeMillis, uptimeMillis())
        generation++
    }

    fun onTransition(
        inputGeneration: Long,
        transition: AssistKeyTransition,
    ): AssistGestureMatch? {
        if (!config.enabled || !policyAllowsInput || inputGeneration != generation) return null
        return when (transition) {
            is AssistKeyTransition.Down -> onDown(transition)
            is AssistKeyTransition.Up -> onUp(transition)
        }
    }

    fun onDeadline(token: Deadline): AssistGestureMatch? {
        if (token !== deadline) return null
        val now = uptimeMillis()
        if (now < token.uptimeMillis) return null
        sequence = Sequence.Idle
        lastEventTimeMillis = maxOf(lastEventTimeMillis, token.uptimeMillis)
        return pendingSingle(token.uptimeMillis, now)
    }

    private fun onDown(event: AssistKeyTransition.Down): AssistGestureMatch? {
        val downTime = event.press.downTimeMillis
        if (event.repeated || downTime <= lastDownTimeMillis) return null
        val now = uptimeMillis()
        if (!acceptTime(downTime, now)) {
            sequence = Sequence.Idle
            return null
        }
        lastDownTimeMillis = downTime

        val pending = (sequence as? Sequence.AwaitingSecond)?.takeIf {
            it.deviceId == event.press.deviceId
        }
        val second = pending != null && downTime < pending.expiresAtMillis
        // A fresh down also replaces a held press whose up was lost.
        sequence = Sequence.Held(event.press, second)
        return if (pending != null && !second) pendingSingle(pending.expiresAtMillis, now) else null
    }

    private fun onUp(event: AssistKeyTransition.Up): AssistGestureMatch? {
        val held = sequence as? Sequence.Held ?: return null
        if (event.press != held.press) return null
        sequence = Sequence.Idle
        val releasedAt = event.eventTimeMillis
        if (!acceptTime(releasedAt, uptimeMillis()) || event.canceled) return null
        val duration = releasedAt - held.press.downTimeMillis
        if (duration > config.timing.maxHoldMillis) return null
        if (duration >= config.timing.longPressMillis) return match(AssistPressGesture.LONG, config.long)
        if (held.second) return match(AssistPressGesture.DOUBLE, config.double)
        if (config.double == ActionSpec.None) return match(AssistPressGesture.SINGLE, config.single)

        val window = config.timing.doublePressMillis
        val expiresAt = releasedAt.coerceAtMost(Long.MAX_VALUE - window) + window
        val token = if (config.single == ActionSpec.None) null else Deadline(expiresAt)
        sequence = Sequence.AwaitingSecond(held.press.deviceId, expiresAt, token)
        return null
    }

    private fun acceptTime(eventTime: Long, now: Long): Boolean {
        if (eventTime < lastEventTimeMillis || eventTime > now ||
            now - eventTime > config.timing.maxDeliveryDelayMillis
        ) return false
        lastEventTimeMillis = eventTime
        return true
    }

    private fun pendingSingle(expiresAt: Long, now: Long): AssistGestureMatch? =
        if (now - expiresAt <= config.timing.maxDeliveryDelayMillis) {
            match(AssistPressGesture.SINGLE, config.single)
        } else {
            null
        }

    private fun match(gesture: AssistPressGesture, action: ActionSpec): AssistGestureMatch? =
        if (action == ActionSpec.None) null else AssistGestureMatch(gesture, action, generation)
}
