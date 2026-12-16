package dev.sam.asteroidsparts.features.assist.gesture

/** Uptime of the original down, shared by all transitions for this physical press. */
internal data class AssistKeyPress(val deviceId: Int, val downTimeMillis: Long)

/** Normalize input from one trusted key before sending it to the recognizer. */
internal sealed interface AssistKeyTransition {
    val press: AssistKeyPress

    data class Down(
        override val press: AssistKeyPress,
        val repeated: Boolean = false,
    ) : AssistKeyTransition

    data class Up(
        override val press: AssistKeyPress,
        val eventTimeMillis: Long,
        val canceled: Boolean = false,
    ) : AssistKeyTransition
}
