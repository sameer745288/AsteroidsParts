package dev.sam.asteroidsparts.features.glyph.calls

/** Android can send two ringing broadcasts, in either order. Blank duplicates must not erase identity. */
internal data class IncomingCallerState(val ringing: Boolean = false, val number: String? = null) {
    fun event(isRinging: Boolean, incomingNumber: String? = null): IncomingCallerState {
        if (!isRinging) return IncomingCallerState()
        return IncomingCallerState(true, incomingNumber?.takeIf { it.isNotBlank() }
            ?: number.takeIf { ringing })
    }
}
