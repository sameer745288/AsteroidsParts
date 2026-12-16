package dev.sam.asteroidsparts.features.glyph.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel

/** Main-thread open/close; callbacks may read the current scope from other threads. */
internal class RuntimeBindingScope(private val create: () -> CoroutineScope) {
    @Volatile
    var current: CoroutineScope? = null
        private set

    fun open(): CoroutineScope? {
        if (current != null) return null
        return create().also { current = it }
    }

    fun close(): Boolean {
        val old = current ?: return false
        current = null
        old.cancel()
        return true
    }
}
