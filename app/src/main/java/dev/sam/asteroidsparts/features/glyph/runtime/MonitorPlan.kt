package dev.sam.asteroidsparts.features.glyph.runtime

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings

internal enum class Monitor { CHARGING, FLIP, CALL, VOLUME }

internal fun monitorPlan(settings: GlyphSettings?, ready: Boolean, phone: Boolean): Set<Monitor> {
    if (!ready || settings?.enabled != true) return emptySet()
    return buildSet {
        if (settings.chargingEnabled) add(Monitor.CHARGING)
        if (settings.flipToGlyphEnabled) add(Monitor.FLIP)
        if (settings.callEnabled && phone) add(Monitor.CALL)
        if (settings.volumeIndicatorEnabled) add(Monitor.VOLUME)
    }
}

/** Main-thread lifecycle. Release old registrations before installing replacements. */
internal class MonitorRegistry(private val start: (Monitor) -> AutoCloseable?) : AutoCloseable {
    private val active = mutableMapOf<Monitor, AutoCloseable>()

    fun remove(id: Monitor) { active.remove(id)?.close() }

    fun reconcile(wanted: Set<Monitor>) {
        (active.keys - wanted).forEach(::remove)
        (wanted - active.keys).forEach { id -> start(id)?.let { active[id] = it } }
    }

    override fun close() = reconcile(emptySet())
}
