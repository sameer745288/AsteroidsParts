package dev.sam.asteroidsparts.features.assist.runtime

import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyPress
import dev.sam.asteroidsparts.features.assist.gesture.AssistKeyTransition

/**
 * Accepts key reports on any Binder thread and forwards them in order to the runtime's lane.
 * The recognizer still rejects late, replayed and unmatched events by timestamp.
 */
internal class AssistKeyIngress(
    private val callingUid: () -> Int,
    private val post: (Runnable) -> Unit,
    private val onTransition: (AssistKeyTransition) -> Unit,
) : AutoCloseable {
    @Volatile private var open = true

    fun onKey(deviceId: Int, down: Boolean, downTime: Long, eventTime: Long, canceled: Boolean) {
        enforceSystem()
        // Physical devices have positive IDs. Injected events use the virtual keyboard.
        if (!open || deviceId <= 0 || downTime <= 0 || eventTime < downTime ||
            (down && canceled)) return
        val press = AssistKeyPress(deviceId, downTime)
        val transition = if (down) AssistKeyTransition.Down(press)
        else AssistKeyTransition.Up(press, eventTime, canceled)
        post { if (open) onTransition(transition) }
    }

    /** Runs [accept] on the runtime's lane, before any key report that follows it. */
    fun onAttach(accept: () -> Unit) {
        enforceSystem()
        post { if (open) accept() }
    }

    // Exact match: another user's system UID is a different number and has no business here.
    private fun enforceSystem() {
        if (callingUid() != SYSTEM_UID) throw SecurityException("Assist Key input is system-only")
    }

    override fun close() {
        open = false
    }

    private companion object {
        const val SYSTEM_UID = 1000
    }
}
