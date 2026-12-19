package dev.sam.asteroidsparts.features.actions.apps

import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherAppCatalogTest {
    @Test fun componentIdentityKeepsMultipleAliasesAndDeduplicatesOnlyExactComponents() {
        val main = app("Planet Camera", "dev.camera", "Main")
        val alias = app("Planet Camera", "dev.camera", "QuickCapture", launcherLabel = "Quick capture")
        val stock = app("Settings", "com.android.settings", "Settings")
        val snapshot = LauncherAppSnapshot(listOf(stock, alias, main, main), Locale.US, 1)
        assertEquals(listOf(main, alias, stock), snapshot.entries)
        assertEquals(alias, snapshot.find(alias.component))
        assertNull(snapshot.find(LauncherComponent("dev.camera", "dev.camera.MissingAlias")))
    }

    @Test fun localeCollationSortsSwedishLettersAfterZAndBreaksLabelTiesByIdentity() {
        val apple = app("äpple", "dev.apple")
        val zeta = app("Zeta", "dev.zeta")
        val ring = app("Åland", "dev.ring")
        val firstEcho = app("Echo", "dev.first")
        val secondEcho = app("echo", "dev.second")
        val snapshot = LauncherAppSnapshot(
            listOf(apple, zeta, secondEcho, ring, firstEcho),
            Locale.forLanguageTag("sv-SE"),
            1,
        )
        assertEquals(listOf(firstEcho, secondEcho, zeta, ring, apple), snapshot.entries)
    }

    @Test fun searchMatchesAppNamesIgnoringCaseAndSurroundingWhitespace() {
        val app = app("Åland Maps", "dev.maps", launcherLabel = "Route shortcut")
        val stock = app("Settings", "com.android.settings")
        val snapshot = LauncherAppSnapshot(listOf(stock, app), Locale.US, 1)
        assertEquals(listOf(app), snapshot.search("  åLAND  "))
        assertEquals(listOf(app), snapshot.search(" route SHORTCUT "))
        assertEquals(emptyList<LauncherApp>(), snapshot.search("missing"))
        assertEquals(emptyList<LauncherApp>(), snapshot.search("dev.maps"))
        assertSame(snapshot.entries, snapshot.search(" "))
    }

    @Test fun refreshKeepsAnUnavailableAssignmentAndRejectsIconsFromOldSnapshots() = runBlocking {
        withTimeout(5_000) {
            val app = app("Camera", "dev.camera", "Alias")
            val assignment = ActionSpec.LaunchApp(app.component)
            val source = FakeApps(listOf(app))
            val job = SupervisorJob()
            val owner = CoroutineScope(job + Dispatchers.Default)
            val catalog = LauncherAppCatalog(source, owner)
            val subscription = launch { catalog.state.collect {} }
            try {
                val first = catalog.ready()
                assertEquals(app, first.find(assignment.component))
                assertEquals("icon 0", catalog.loadIcon(first, assignment.component))
                assertEquals("icon 0", catalog.loadIcon(first, assignment.component))
                assertEquals(1, source.iconLoads.get())

                source.apps = emptyList()
                source.refresh()
                val missing = catalog.ready { it.entries.isEmpty() }
                assertNull(missing.find(assignment.component))
                assertEquals(app.component, assignment.component)
                assertNull(catalog.loadIcon(first, assignment.component))
                assertNull(catalog.loadIcon(missing, assignment.component))

                source.apps = listOf(app.copy(appLabel = "New Camera"))
                source.refresh()
                val restored = catalog.ready { it.find(app.component) != null }
                assertEquals("New Camera", restored.find(app.component)?.appLabel)
                assertEquals("icon 2", catalog.loadIcon(restored, assignment.component))
                assertEquals(2, source.iconLoads.get())
            } finally {
                subscription.cancelAndJoin()
                job.cancelAndJoin()
            }
        }
    }

    @Test fun sameIdentityIconReplacementEmitsNewSnapshotAndInvalidatesCache() = runBlocking {
        withTimeout(5_000) {
            val app = app("Camera", "dev.camera")
            val source = FakeApps(listOf(app))
            val job = SupervisorJob()
            val owner = CoroutineScope(job + Dispatchers.Default)
            val catalog = LauncherAppCatalog(source, owner)
            val subscription = launch { catalog.state.collect {} }
            try {
                val first = catalog.ready()
                assertEquals("icon 0", catalog.loadIcon(first, app.component))
                source.refresh()
                val replacement = catalog.ready { it !== first }
                assertEquals(first.entries, replacement.entries)
                assertNull(catalog.loadIcon(first, app.component))
                assertEquals("icon 1", catalog.loadIcon(replacement, app.component))
            } finally {
                subscription.cancelAndJoin()
                job.cancelAndJoin()
            }
        }
    }

    @Test fun subscribersShareObservationAndDiscoveryAndIconsUseTheWorker() = runBlocking {
        withTimeout(5_000) {
            val app = app("Camera", "dev.camera")
            val source = FakeApps(listOf(app))
            val job = SupervisorJob()
            val owner = CoroutineScope(job + Dispatchers.Default)
            Executors.newSingleThreadExecutor { Thread(it, "catalog-test-worker") }.asCoroutineDispatcher().use { worker ->
                try {
                    val workerThread = withContext(worker) { Thread.currentThread() }
                    val catalog = LauncherAppCatalog(source, owner, worker)
                    assertSame(LauncherAppCatalogState.Loading, catalog.state.value)
                    assertEquals(0, source.subscriptions.value)
                    val first = launch(start = CoroutineStart.UNDISPATCHED) { catalog.state.collect {} }
                    val second = launch(start = CoroutineStart.UNDISPATCHED) { catalog.state.collect {} }
                    val snapshot = catalog.ready()
                    assertEquals(1, source.subscriptions.value)
                    assertEquals(1, source.listCalls.get())
                    assertNotNull(catalog.loadIcon(snapshot, app.component))
                    assertSame(workerThread, source.listThread)
                    assertSame(workerThread, source.iconThread)
                    first.cancelAndJoin()
                    assertEquals(1, source.subscriptions.value)
                    second.cancelAndJoin()
                    source.subscriptions.first { it == 0 }
                    catalog.state.first { it == LauncherAppCatalogState.Loading }
                    assertNull(catalog.loadIcon(snapshot, app.component))
                } finally {
                    job.cancelAndJoin()
                }
            }
        }
    }

    @Test fun deniedQueryIsUnavailableAndPackageRefreshCanRecover() = runBlocking {
        withTimeout(5_000) {
            val source = FakeApps(emptyList()).apply { allowQuery = false }
            val job = SupervisorJob()
            val catalog = LauncherAppCatalog(source, CoroutineScope(job + Dispatchers.Default))
            val subscription = launch { catalog.state.collect {} }
            try {
                assertEquals(LauncherAppCatalogState.Unavailable,
                    catalog.state.first { it == LauncherAppCatalogState.Unavailable })
                source.allowQuery = true
                source.refresh()
                assertTrue(catalog.ready().entries.isEmpty())
            } finally {
                subscription.cancelAndJoin()
                job.cancelAndJoin()
            }
        }
    }

    @Test fun retryRecoversFromLoadErrorWithoutLeakingPackageObservation() = runBlocking {
        withTimeout(5_000) {
            val source = FakeApps(listOf(app("Camera", "dev.camera"))).apply { failQuery = true }
            val job = SupervisorJob()
            val catalog = LauncherAppCatalog(source, CoroutineScope(job + Dispatchers.Default))
            val first = launch { catalog.state.collect {} }
            try {
                catalog.state.first { it == LauncherAppCatalogState.Error }
                assertEquals(1, source.subscriptions.value)
                source.failQuery = false
                catalog.retry()
                assertEquals("Camera", catalog.ready().entries.single().appLabel)
                assertEquals(1, source.subscriptions.value)
                first.cancelAndJoin()
                source.subscriptions.first { it == 0 }
                // Collecting here would subscribe and could restart discovery before this reset.
                while (catalog.state.value != LauncherAppCatalogState.Loading) delay(1)

                val reopened = launch { catalog.state.collect {} }
                catalog.ready()
                assertEquals(1, source.subscriptions.value)
                assertEquals(3, source.listCalls.get())
                reopened.cancelAndJoin()
                assertEquals(0, source.subscriptions.first { it == 0 })
            } finally {
                first.cancelAndJoin()
                job.cancelAndJoin()
            }
        }
    }

    @Test fun replacementDuringIconLoadRejectsOldResult() = runBlocking {
        withTimeout(5_000) {
            val app = app("Camera", "dev.camera")
            val entered = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val source = FakeApps(listOf(app))
            val slowIcons = object : LauncherAppSource<String> by source {
                override fun loadIcon(component: LauncherComponent): String? {
                    entered.complete(Unit)
                    runBlocking { finish.await() }
                    return source.loadIcon(component)
                }
            }
            val job = SupervisorJob()
            val catalog = LauncherAppCatalog(slowIcons, CoroutineScope(job + Dispatchers.Default))
            val subscription = launch { catalog.state.collect {} }
            try {
                val first = catalog.ready()
                val oldIcon = async { catalog.loadIcon(first, app.component) }
                try {
                    entered.await()
                    source.refresh()
                    val replacement = catalog.ready { it !== first }
                    finish.complete(Unit)
                    assertNull(oldIcon.await())
                    assertEquals("icon 1", catalog.loadIcon(replacement, app.component))
                } finally {
                    finish.complete(Unit)
                }
            } finally {
                subscription.cancelAndJoin()
                job.cancelAndJoin()
            }
        }
    }

    @Test fun retainedSessionSharesRowsAndPreviewUntilPackageRefreshOrStop() = runBlocking {
        withTimeout(5_000) {
            val alias = app("Camera", "dev.camera", "Quick", "Quick capture")
            val source = FakeApps(listOf(alias))
            val retained = MutableStateFlow(false)
            val indexed = object : LauncherAppSource<String> by source {
                override fun list(): List<LauncherApp> = source.list().also { retained.value = true }
                override fun releaseIcons() { retained.value = false }
            }
            val job = SupervisorJob()
            val catalog = LauncherAppCatalog(indexed, CoroutineScope(job + Dispatchers.Default))
            val session = launch(start = CoroutineStart.UNDISPATCHED) { catalog.state.collect {} }
            try {
                val first = catalog.ready()
                repeat(6) {
                    val snapshot = catalog.ready()
                    assertSame(first, snapshot)
                    val result = snapshot.search("quick").single()
                    assertEquals("icon 0", catalog.loadIcon(snapshot, result.component))
                    assertEquals("icon 0", catalog.cachedIcon(snapshot, alias.component))
                }
                assertEquals(1, source.listCalls.get())
                assertEquals(1, source.iconLoads.get())
                assertEquals(1, source.subscriptions.value)
                source.refresh()
                val second = catalog.ready { it !== first }
                assertNull(catalog.cachedIcon(first, alias.component))
                assertNull(catalog.cachedIcon(second, alias.component))
                assertEquals("icon 1", catalog.loadIcon(second, alias.component))
                assertTrue(retained.value)
                session.cancelAndJoin()
                retained.first { !it }
                assertEquals(0, source.subscriptions.value)
                assertNull(catalog.cachedIcon(second, alias.component))
            } finally {
                job.cancelAndJoin()
            }
        }
    }

    private suspend fun LauncherAppCatalog<String>.ready(
        predicate: (LauncherAppSnapshot) -> Boolean = { true },
    ) = state.filterIsInstance<LauncherAppCatalogState.Ready>().first { predicate(it.snapshot) }.snapshot

    private fun app(label: String, packageName: String, name: String = "Main", launcherLabel: String? = null) =
        LauncherApp(LauncherComponent(packageName, "$packageName.$name"), label, launcherLabel)

    private class FakeApps(@Volatile var apps: List<LauncherApp>) : LauncherAppSource<String> {
        private val revision = MutableStateFlow(0)
        val subscriptions = MutableStateFlow(0)
        val listCalls = AtomicInteger()
        val iconLoads = AtomicInteger()
        @Volatile var allowQuery = true
        @Volatile var failQuery = false
        @Volatile var listThread: Thread? = null
        @Volatile var iconThread: Thread? = null

        fun refresh() = revision.update { it + 1 }

        override fun changes() = revision
            .onStart { subscriptions.update { it + 1 } }
            .map { Unit }
            .onCompletion { subscriptions.update { it - 1 } }

        override fun list(): List<LauncherApp> {
            listThread = Thread.currentThread()
            listCalls.incrementAndGet()
            if (!allowQuery) throw SecurityException("launcher query denied")
            if (failQuery) error("launcher temporarily unavailable")
            return apps
        }

        override fun loadIcon(component: LauncherComponent): String? {
            iconThread = Thread.currentThread()
            iconLoads.incrementAndGet()
            return "icon ${revision.value}".takeIf { apps.any { it.component == component } }
        }
    }
}
