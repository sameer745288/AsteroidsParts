package dev.sam.asteroidsparts.features.glyph.calls

/** Ringing calls are ordered by first observed ringing event; one SIM going idle cannot clear another. */
internal data class SimCallState(val ringing: Map<Int, IncomingCallerState> = emptyMap()) {
    fun event(subId: Int, isRinging: Boolean, number: String? = null): SimCallState {
        if (!isRinging) return copy(ringing = ringing - subId)
        return copy(ringing = ringing + (subId to (ringing[subId] ?: IncomingCallerState()).event(true, number)))
    }
    fun retain(active: Set<Int>): SimCallState = copy(ringing = ringing.filterKeys { it in active })
    fun selected(): Pair<Int, IncomingCallerState>? = ringing.entries.firstOrNull()?.let { it.key to it.value }
}

/** Never guess which SIM owns an untagged number when multiple SIMs are active. */
internal fun resolveBroadcastSubscription(tagged: Int?, registered: Set<Int>, singleSimConfirmed: Boolean): Int? =
    if (tagged != null) tagged.takeIf { it in registered }
    else registered.singleOrNull().takeIf { singleSimConfirmed }
