package dev.sam.asteroidsparts.features.actions.apps

import dev.sam.asteroidsparts.features.actions.LauncherComponent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherIconCacheTest {
    @Test fun cacheEvictsLeastRecentlyUsedIconAtCapacity() = runBlocking {
        val cache = LauncherIconCache<String>(2)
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
        val cache = LauncherIconCache<String>(2)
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
        val cache = LauncherIconCache<String>(2)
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
        val cache = LauncherIconCache<String>(2)
        val revision = cache.invalidate()
        val key = component("Alias")
        assertNull(cache.get(revision, key) { null })
        assertEquals("later", cache.get(revision, key) { "later" })
    }

    private fun component(name: String) = LauncherComponent("dev.example", "dev.example.$name")
}
