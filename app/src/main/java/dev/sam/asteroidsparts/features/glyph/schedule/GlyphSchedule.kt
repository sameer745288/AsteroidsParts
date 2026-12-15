package dev.sam.asteroidsparts.features.glyph.schedule

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

internal data class ScheduleStatus(val paused: Boolean = false, val next: Instant? = null)

internal data class GlyphSchedule(
    val enabled: Boolean = false,
    val start: Int = 1320,
    val end: Int = 420,
    val days: Int = 127,
) {
    val valid get() = start in 0..1439 && end in 0..1439 && start != end && days in 1..127

    fun evaluate(clock: Clock = Clock.systemDefaultZone()): ScheduleStatus =
        evaluate(clock.instant(), clock.zone)

    fun evaluate(now: Instant, zone: ZoneId): ScheduleStatus {
        if (!enabled || !valid) return ScheduleStatus()
        val today = now.atZone(zone).toLocalDate()
        // Earlier occurrence in overlaps. Clamp gaps to the first real instant.
        fun boundary(offset: Long, minutes: Int): Instant {
            val local = today.plusDays(offset).atStartOfDay().plusMinutes(minutes.toLong())
            val transition = zone.rules.getTransition(local)
            return if (transition?.isGap == true) transition.instant else local.atZone(zone).toInstant()
        }
        var until: Instant? = null
        // Include the previous start and a second week if a DST gap swallows a window.
        for (offset in -2L..15L) {
            val day = today.plusDays(offset).dayOfWeek.value
            if (days and (1 shl (day - 1)) == 0) continue
            val from = boundary(offset, start)
            val to = boundary(if (end < start) offset + 1 else offset, end)
            if (to <= from || to <= now) continue
            if (from > (until ?: now)) return ScheduleStatus(until != null, until ?: from)
            until = maxOf(until ?: to, to)
        }
        return ScheduleStatus(until != null, until)
    }

    companion object {
        fun restore(enabled: Boolean?, start: Int?, end: Int?, days: Int?): GlyphSchedule {
            val defaults = GlyphSchedule()
            val safeStart = start?.takeIf { it in 0..1439 }
            val safeEnd = end?.takeIf { it in 0..1439 }
            val safeDays = days?.takeIf { it in 0..127 }
            return GlyphSchedule(enabled == true && safeStart != null && safeEnd != null && safeDays != null,
                safeStart ?: defaults.start, safeEnd ?: defaults.end, safeDays ?: defaults.days)
        }
    }
}
