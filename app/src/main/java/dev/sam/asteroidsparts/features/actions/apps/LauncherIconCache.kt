package dev.sam.asteroidsparts.features.actions.apps

import dev.sam.asteroidsparts.features.actions.LauncherComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The worker scope owns shared decodes. Only current consumers keep a request alive. */
internal class LauncherIconCache<Icon : Any>(
    private val capacity: Int,
    private val workerScope: CoroutineScope,
) {
    init {
        require(capacity > 0)
    }

    private class Request<T>(val task: Deferred<T?>, var consumers: Int = 0)

    private val lock = Any()
    private val decodes = Semaphore(2)
    private val pending = mutableMapOf<LauncherComponent, Request<Icon>>()
    private val entries = LinkedHashMap<LauncherComponent, Icon>(16, 0.75f, true)
    private var revision = 0L

    fun invalidate(): Long {
        val obsolete: List<Request<Icon>>
        val next = synchronized(lock) {
            entries.clear()
            obsolete = pending.values.toList()
            pending.clear()
            ++revision
        }
        obsolete.forEach { it.task.cancel() }
        return next
    }

    fun cached(snapshotRevision: Long, component: LauncherComponent): Icon? = synchronized(lock) {
        if (snapshotRevision == revision) entries[component] else null
    }

    suspend fun get(
        snapshotRevision: Long,
        component: LauncherComponent,
        load: suspend () -> Icon?,
    ): Icon? {
        val request = synchronized(lock) {
            if (snapshotRevision != revision) return null
            entries[component]?.let { return it }
            pending.getOrPut(component) {
                Request(workerScope.async(start = CoroutineStart.LAZY) {
                    decodes.withPermit {
                        currentCoroutineContext().ensureActive()
                        load()
                    }
                })
            }.also { it.consumers++ }
        }
        try {
            val icon = request.task.await() ?: return null
            return synchronized(lock) {
                if (snapshotRevision != revision) return null
                entries[component] = icon
                if (entries.size > capacity) {
                    val oldest = entries.entries.iterator()
                    oldest.next()
                    oldest.remove()
                }
                icon
            }
        } catch (cancelled: CancellationException) {
            // An obsolete snapshot cancels its work. Propagate actual caller cancellation.
            currentCoroutineContext().ensureActive()
            return null
        } finally {
            val abandoned = synchronized(lock) {
                --request.consumers == 0 && pending.remove(component, request)
            }
            if (abandoned) request.task.cancel()
        }
    }
}
