package dev.sam.asteroidsparts.features.actions

internal enum class RingerMode { NORMAL, VIBRATE, SILENT }

/** Reads and changes the phone's real sound mode. Nothing here remembers a position. */
internal interface RingerControl {
    /** Null when the sound service is unavailable. */
    fun mode(): RingerMode?
    fun set(mode: RingerMode): ActionResult
}

/** One policy for the fixed sound modes and for cycling, whichever route changes them. */
internal class RingerSwitcher(
    private val control: RingerControl,
    private val hasVibrator: () -> Boolean,
    /** Null when Glyph settings cannot be read. */
    private val flipManagesRinger: Boolean?,
) {
    fun apply(action: RingerAction): ActionResult {
        val current = control.mode() ?: return ActionResult.Refused(ActionRefusal.SERVICE_UNAVAILABLE)
        val target = when (action) {
            RingerAction.NORMAL -> RingerMode.NORMAL
            RingerAction.VIBRATE -> RingerMode.VIBRATE
            RingerAction.SILENT -> RingerMode.SILENT
            RingerAction.CYCLE -> current.next()
        }
        if (target == current) return ActionResult.AlreadySet
        if (target == RingerMode.VIBRATE && !hasVibrator()) {
            return ActionResult.Refused(ActionRefusal.NO_VIBRATOR)
        }
        // Flip restores a lease on face-up. Treat a configured ringer override as its owner.
        return when (flipManagesRinger) {
            null -> ActionResult.Refused(ActionRefusal.RINGER_SETTINGS_UNAVAILABLE)
            true -> ActionResult.Refused(ActionRefusal.FLIP_MANAGES_RINGER)
            false -> control.set(target)
        }
    }

    private fun RingerMode.next() = when (this) {
        RingerMode.NORMAL -> if (hasVibrator()) RingerMode.VIBRATE else RingerMode.SILENT
        RingerMode.VIBRATE -> RingerMode.SILENT
        RingerMode.SILENT -> RingerMode.NORMAL
    }
}
