package dev.sam.asteroidsparts.features.glyph.charging

/** Connection edges, not every battery percentage update. The first sticky reading is a baseline. */
internal sealed interface ChargingEvent {
    data class Connected(val fraction: Float?) : ChargingEvent
    data object Disconnected : ChargingEvent
}

internal class ChargingConnectionTracker {
    private var previous: Boolean? = null

    fun update(plugged: Boolean, level: Int, scale: Int): ChargingEvent? {
        val old = previous
        previous = plugged
        if (old == null || old == plugged) return null
        if (!plugged) return ChargingEvent.Disconnected
        return ChargingEvent.Connected(batteryFraction(level, scale))
    }
}

internal fun batteryFraction(level: Int, scale: Int): Float? =
    if (scale > 0 && level in 0..scale) level.toFloat() / scale else null
