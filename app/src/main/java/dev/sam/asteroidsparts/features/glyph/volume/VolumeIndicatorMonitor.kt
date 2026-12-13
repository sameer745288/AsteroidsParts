package dev.sam.asteroidsparts.features.glyph.volume

import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame

/** Authoritative local STREAM_MUSIC reading; no assumed platform volume step count. */
internal data class MediaVolumeReading(
    val current: Int, val minimum: Int, val maximum: Int,
    val muted: Boolean = false, val fixed: Boolean = false,
) {
    val fraction: Float? get() = when {
        fixed || minimum < 0 || maximum <= minimum -> null
        muted -> 0f
        else -> ((current.toLong() - minimum).toDouble() / (maximum.toLong() - minimum))
            .coerceIn(0.0, 1.0).toFloat()
    }

    fun frame(style: VolumeIndicatorStyle = VolumeIndicatorStyle.FRACTIONAL_FILL): GlyphFrame =
        fraction?.let { style.frame(GlyphStrip.RIGHT, it) }
        ?: GlyphFrame.Off

    fun canonical(): MediaVolumeReading = if (fraction == null) this
        else copy(current = current.coerceIn(minimum, maximum))
}

internal enum class MediaVolumeEvent { ADJUSTMENT, BASELINE, RECONCILE }

/** Replace the debug hint adapter with a privileged ROM observer without changing policy/output.
 * All calls/callbacks are confined to the host thread. Registration owns its partial cleanup.
 */
internal interface MediaVolumeEventSource {
    fun read(): MediaVolumeReading?
    fun observe(onEvent: (MediaVolumeEvent) -> Unit): AutoCloseable
}

/** Pure event-driven lifecycle. The host schedules the single absolute expiry, never polls.
 * Zero/mute removes the request immediately, allowing underlying playback to resume.
 * Higher-priority preemption does not renew the deadline; the coordinator checks it too.
 */
internal class VolumeIndicatorMonitor(
    private val source: MediaVolumeEventSource,
    private val nowMillis: () -> Long,
    private val publish: (GlyphFrame?, Long?) -> Unit,
    private val report: (String) -> Unit = {},
    private val onChanged: () -> Unit = {},
) : AutoCloseable {
    private var running = false
    private var enabled = false
    private var allowed = false
    private var style = VolumeIndicatorStyle.FRACTIONAL_FILL
    private var closed = false
    private var observing = false
    private var registration: AutoCloseable? = null
    private var generation = 0L
    private var baseline: MediaVolumeReading? = null
    private var previous: GlyphFrame? = null
    private var lastNow: Long? = null
    var deadlineMs: Long? = null
        private set
    val registered: Boolean get() = observing

    fun start() {
        if (closed || running) return
        running = true
        reconcile()
    }

    fun update(enabled: Boolean, policyAllowed: Boolean, style: VolumeIndicatorStyle = this.style) {
        if (closed) return
        val eligibilityChanged = this.enabled != enabled || allowed != policyAllowed
        val styleChanged = this.style != style
        if (!eligibilityChanged && !styleChanged) return
        this.enabled = enabled
        allowed = policyAllowed
        this.style = style
        if (eligibilityChanged) {
            report(if (!enabled) "feature_disabled" else if (!allowed) "policy_blocked" else "policy_allowed_waiting_for_adjustment")
            reconcile()
        }
        if (styleChanged) {
            tick() // Style changes cannot revive an expired request or extend its deadline.
            if (running && enabled && allowed && previous != null) {
                val frame = baseline?.frame(style)
                if (frame != null && !frame.isOff() && !frame.sameChannels(checkNotNull(previous))) {
                    previous = frame
                    publish(frame, deadlineMs)
                }
            }
            report("style_changed style=$style expires=$deadlineMs; generated update, not a volume event")
            onChanged()
        }
    }

    private fun reconcile() {
        if (!running || !enabled || !allowed) { stopObserving(); return }
        if (observing) return
        val token = ++generation
        observing = true
        try {
            registration = source.observe { event ->
                if (!closed && observing && token == generation) changed(event)
            }
            baseline = read()
            lastNow = nowMillis()
            report("registered baseline=${baseline ?: "unavailable"}; no playback")
        } catch (error: RuntimeException) {
            stopObserving()
            report("registration_failed ${error.javaClass.simpleName}; reconnect or toggle feature to retry")
        }
        onChanged()
    }

    private fun read(): MediaVolumeReading? = try { source.read()?.canonical() }
        catch (error: RuntimeException) {
            report("read_failed ${error.javaClass.simpleName}")
            null
        }

    private fun changed(event: MediaVolumeEvent) {
        val now = nowMillis()
        if (now < 0 || lastNow?.let { now < it } == true) {
            clear("clock_reset")
            baseline = read()
            lastNow = now
            onChanged()
            return
        }
        tick()
        val reading = read()
        val old = baseline
        baseline = reading
        lastNow = now
        if (reading?.fraction == null) {
            clear("unsupported_or_unavailable")
        } else if (event == MediaVolumeEvent.BASELINE || old?.fraction == null ||
            old.minimum != reading.minimum || old.maximum != reading.maximum || old.fixed != reading.fixed) {
            clear("baseline_changed")
        } else if (event == MediaVolumeEvent.RECONCILE) {
            // Screen wake never synthesizes a volume event from an old cached reading.
            if (old != reading) clear("baseline_changed")
        } else if (old == reading) {
            report("duplicate reading=$reading; deadline unchanged")
        } else {
            val frame = reading.frame(style)
            val fraction = checkNotNull(reading.fraction)
            if (frame.isOff()) clear("minimum_or_mute")
            else {
                deadlineMs = now.coerceAtMost(Long.MAX_VALUE - DISPLAY_MS) + DISPLAY_MS
                // The deadline must update even if two real steps quantize to the same frame.
                previous = frame
                publish(frame, deadlineMs)
            }
            report("changed current=${reading.current} min=${reading.minimum} max=${reading.maximum} " +
                "muted=${reading.muted} style=$style fraction=$fraction lit=${frame.copyChannels().count { it > 0 }} expires=$deadlineMs")
        }
        onChanged()
    }

    fun tick() {
        val now = nowMillis()
        if (deadlineMs?.let { now >= it || now < 0 || lastNow?.let { old -> now < old } == true } == true) {
            clear("expired")
            onChanged()
        }
    }

    private fun clear(reason: String) {
        val held = previous != null
        previous = null
        deadlineMs = null
        if (held) { publish(null, null); report("released $reason") }
    }

    private fun stopObserving() {
        ++generation
        observing = false
        val old = registration
        registration = null
        baseline = null
        lastNow = null
        clear("monitor_ineligible")
        try {
            old?.close()
            if (old != null) report("unregistered")
        } catch (error: RuntimeException) {
            report("cleanup_failed ${error.javaClass.simpleName}; callbacks invalidated")
        }
        onChanged()
    }

    fun stop() {
        if (closed) return
        running = false
        stopObserving()
    }

    override fun close() {
        if (closed) return
        stop()
        closed = true
    }

    companion object {
        /** Initial tuning constant, measured from the latest genuine adjustment. */
        const val DISPLAY_MS = 1500L
    }
}
