package dev.sam.asteroidsparts.features.actions

/** A single stored value keeps the action kind and its arguments together. */
internal object ActionSpecCodec {
    fun encode(action: ActionSpec): String = when (action) {
        ActionSpec.None -> "none"
        is ActionSpec.Function -> "function:${action.function.persistentId}"
        is ActionSpec.LaunchApp -> with(action.component) { "app:$packageName/$className" }
    }

    fun decode(value: String?): ActionSpec {
        if (value == null || value == "none") return ActionSpec.None
        val kind = value.substringBefore(':')
        val payload = value.substringAfter(':', missingDelimiterValue = "")
        return when (kind) {
            "function" -> BuiltInFunction.entries.firstOrNull { it.persistentId == payload }
                ?.let { ActionSpec.Function(it) } ?: ActionSpec.None
            "app" -> decodeComponent(payload)
            else -> ActionSpec.None
        }
    }

    private fun decodeComponent(payload: String): ActionSpec {
        val separator = payload.indexOf('/')
        if (separator < 0) return ActionSpec.None
        return try {
            ActionSpec.LaunchApp(LauncherComponent(
                packageName = payload.substring(0, separator),
                className = payload.substring(separator + 1),
            ))
        } catch (_: IllegalArgumentException) {
            ActionSpec.None
        }
    }
}
