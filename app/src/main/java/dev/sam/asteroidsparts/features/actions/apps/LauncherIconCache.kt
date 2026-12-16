package dev.sam.asteroidsparts.features.actions.apps

import dev.sam.asteroidsparts.features.actions.LauncherComponent
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes icon loads and lets invalidation proceed while a load is in flight. */
internal class LauncherIconCache<Icon : Any>(private val capacity: Int) {
    init {
        require(capacity > 0)
    }

    private val lock = Any()
    private val loads = Mutex()
    private val entries = LinkedHashMap<LauncherComponent, Icon>(16, 0.75f, true)
    private var revision = 0L

    fun invalidate(): Long = synchronized(lock) {
        entries.clear()
        ++revision
    }

    suspend fun get(
        snapshotRevision: Long,
        component: LauncherComponent,
        load: suspend () -> Icon?,
    ): Icon? = loads.withLock {
        synchronized(lock) {
            if (snapshotRevision != revision) return null
            entries[component]?.let { return it }
        }

        val icon = load() ?: return null
        currentCoroutineContext().ensureActive()
        synchronized(lock) {
            if (snapshotRevision != revision) return null
            entries[component] = icon
            if (entries.size > capacity) {
                val oldest = entries.entries.iterator()
                oldest.next()
                oldest.remove()
            }
        }
        icon
    }
}
