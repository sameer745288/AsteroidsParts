package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings

/** No notification title, text or person information is needed to classify a call. */
internal object VoipCallSignal {
    fun incoming(callType: Int?, categoryCall: Boolean, fullScreen: Boolean, groupSummary: Boolean): Boolean {
        if (groupSummary) return false
        // CallStyle incoming=1, ongoing=2, screening=3. Never override an explicit type.
        return if (callType != null) callType == 1 else categoryCall && fullScreen
    }
}

internal data class VoipCallEvent(val packageName: String, val firstSeenMs: Long)
internal data class VoipCallState(val events: Map<String, VoipCallEvent> = emptyMap()) {
    fun post(key: String, pkg: String, incoming: Boolean, now: Long): VoipCallState {
        if (!incoming) return remove(key)
        if (events[key]?.packageName == pkg) return this // Duplicate posts do not extend the deadline.
        return copy(events = events + (key to VoipCallEvent(pkg, now)))
    }
    fun remove(key: String): VoipCallState = copy(events = events - key)
}

internal data class VoipPlaybackConfig(val event: VoipCallEvent, val pattern: String, val reverse: Boolean, val brightness: Int) {
    companion object {
        const val MAX_RING_MS = 60_000L
        fun resolve(state: VoipCallState, settings: GlyphSettings?, policy: GlyphRuntimePolicy,
                    cellularRinging: Boolean, now: Long): VoipPlaybackConfig? {
            if (cellularRinging || settings == null || !settings.enabled || !settings.callEnabled ||
                policy !is GlyphRuntimePolicy.Allowed) return null
            val event = state.events.values.filter { now - it.firstSeenMs in 0 until MAX_RING_MS &&
                settings.appCalls[it.packageName]?.enabled == true }.minByOrNull { it.firstSeenMs } ?: return null
            val rule = settings.appCalls.getValue(event.packageName)
            return VoipPlaybackConfig(event, rule.pattern, rule.reverse, policy.brightnessLevel)
        }
    }
}
