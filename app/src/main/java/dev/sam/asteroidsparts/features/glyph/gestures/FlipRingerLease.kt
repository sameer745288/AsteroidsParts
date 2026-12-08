package dev.sam.asteroidsparts.features.glyph.gestures

/** Restore only a mode we actually changed, and only if it is still selected. */
internal class FlipRingerLease(private val read: () -> Int, private val write: (Int) -> Unit) {
    private var original: Int? = null
    private var applied: Int? = null

    fun enter(target: Int) {
        release()
        val before = read()
        if (before == target) return
        write(target)
        if (read() == target) { original = before; applied = target }
    }

    fun release() {
        val before = original ?: return
        try { if (read() == applied) write(before) }
        finally { original = null; applied = null }
    }
}
