package dev.sam.asteroidsparts.features.actions.apps

import dev.sam.asteroidsparts.features.actions.LauncherComponent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconCacheTest {
    @Test fun cacheEvictsLeastRecentlyUsedIconAtCapacity() = runBlocking {
        val cache = LauncherIconCache<String>(2, this)
        val revision = cache.invalidate()
        val first = component("First")
        val second = component("Second")
        val third = component("Third")
        cache.get(revision, first) { "first" }
        cache.get(revision, second) { "second" }
        assertEquals("first", cache.get(revision, first) { error("expected hit") })
        cache.get(revision, third) { "third" }
        assertEquals("first", cache.get(revision, first) { error("expected hit") })
        assertEquals("new second", cache.get(revision, second) { "new second" })
    }

    @Test fun invalidationRejectsOldRequestsAndPreventsAnInFlightLoadFromRepopulating() = runBlocking {
        val cache = LauncherIconCache<String>(2, this)
        val first = cache.invalidate()
        val key = component("Main")
        val loading = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val old = async {
            cache.get(first, key) {
                loading.complete(Unit)
                finish.await()
                "old"
            }
        }
        loading.await()
        val latest = cache.invalidate()
        finish.complete(Unit)
        assertNull(old.await())
        assertNull(cache.get(first, key) { error("stale request must never load") })
        assertEquals("new", cache.get(latest, key) { "new" })
    }

    @Test fun concurrentSameComponentSharesTheFirstSuccessfulLoad() = runBlocking {
        val cache = LauncherIconCache<String>(2, this)
        val revision = cache.invalidate()
        val key = component("Main")
        val release = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            cache.get(revision, key) {
                release.await()
                "shared"
            }
        }
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            cache.get(revision, key) { error("same component should hit the cache") }
        }
        release.complete(Unit)
        assertEquals("shared", first.await())
        assertEquals("shared", second.await())
    }

    @Test fun missingIconsCanBeRetriedWithinTheSameSnapshot() = runBlocking {
        val cache = LauncherIconCache<String>(2, this)
        val revision = cache.invalidate()
        val key = component("Alias")
        assertNull(cache.get(revision, key) { null })
        assertEquals("later", cache.get(revision, key) { "later" })
    }

    @Test fun warmHitsBypassBothDecodersAndCancelledQueueEntriesNeverLoad() = runBlocking {
        withTimeout(5_000) {
            val cache = LauncherIconCache<String>(48, this)
            val revision = cache.invalidate()
            val warm = component("Warm")
            cache.get(revision, warm) { "warm" }
            val release = CompletableDeferred<Unit>()
            val started = List(2) { CompletableDeferred<Unit>() }
            val loaders = started.mapIndexed { i, signal ->
                async {
                    cache.get(revision, component("Busy$i")) {
                        signal.complete(Unit)
                        release.await()
                        "decoded"
                    }
                }
            }
            started.forEach { it.await() }
            assertEquals("warm", cache.get(revision, warm) { error("expected immediate hit") })
            var obsoleteLoads = 0
            val obsolete = List(100) { index ->
                async(start = CoroutineStart.UNDISPATCHED) {
                    cache.get(revision, component("Gone$index")) {
                        obsoleteLoads++
                        "unused"
                    }
                }
            }
            val next = async(start = CoroutineStart.UNDISPATCHED) {
                cache.get(revision, component("Visible")) { "visible" }
            }
            kotlinx.coroutines.yield()
            assertFalse(next.isCompleted)
            obsolete.forEach { it.cancelAndJoin() }
            release.complete(Unit)
            loaders.forEach { assertEquals("decoded", it.await()) }
            assertEquals("visible", next.await())
            assertEquals(0, obsoleteLoads)
        }
    }

    @Test fun leavingOneOfTwoConsumersKeepsTheSharedDecodeAlive() = runBlocking {
        withTimeout(5_000) {
            val cache = LauncherIconCache<String>(2, this)
            val revision = cache.invalidate()
            val key = component("Alias")
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val row = async {
                cache.get(revision, key) {
                    started.complete(Unit)
                    release.await()
                    "same icon"
                }
            }
            started.await()
            val preview = async(start = CoroutineStart.UNDISPATCHED) {
                cache.get(revision, key) { error("must share decode") }
            }
            row.cancelAndJoin()
            release.complete(Unit)
            assertEquals("same icon", preview.await())
            assertEquals("same icon", cache.cached(revision, key))
        }
    }

    @Test fun lastConsumerCancelsActiveWorkAndLeavesNoFailedEntry() = runBlocking {
        withTimeout(5_000) {
            val cache = LauncherIconCache<String>(2, this)
            val revision = cache.invalidate()
            val key = component("Removed")
            val started = CompletableDeferred<Unit>()
            val stopped = CompletableDeferred<Unit>()
            val row = async {
                cache.get(revision, key) {
                    started.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        stopped.complete(Unit)
                    }
                }
            }
            started.await()
            row.cancelAndJoin()
            stopped.await()
            assertNull(cache.cached(revision, key))
            assertEquals("replacement", cache.get(revision, key) { "replacement" })
        }
    }

    @Test fun failedConcurrentRequestsShareOneAttemptAndCanRetry() = runBlocking {
        withTimeout(5_000) {
            val cache = LauncherIconCache<String>(48, this)
            val revision = cache.invalidate()
            val key = component("Alias")
            var loads = 0
            val consumers = List(10) {
                async(start = CoroutineStart.UNDISPATCHED) {
                    cache.get(revision, key) {
                        loads++
                        null
                    }
                }
            }
            consumers.forEach { assertNull(it.await()) }
            assertEquals(1, loads)
            assertEquals("retry", cache.get(revision, key) { "retry" })
        }
    }

    @Test fun fastLookupUsesTheSameLruBoundAndRejectsStaleRevisions() = runBlocking {
        val cache = LauncherIconCache<String>(48, this)
        val revision = cache.invalidate()
        val keys = List(49) { component("Key$it") }
        keys.take(48).forEach { key -> cache.get(revision, key) { key.className } }
        assertEquals(keys.first().className, cache.cached(revision, keys.first()))
        cache.get(revision, keys.last()) { "last" }
        assertNull(cache.cached(revision, keys[1]))
        assertEquals(48, keys.count { cache.cached(revision, it) != null })
        val next = cache.invalidate()
        assertTrue(keys.none { cache.cached(revision, it) != null || cache.cached(next, it) != null })
    }

    private fun component(name: String) = LauncherComponent("dev.example", "dev.example.$name")
}
