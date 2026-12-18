package dev.sam.asteroidsparts.features.assist

import dev.sam.asteroidsparts.features.actions.LauncherComponent
import dev.sam.asteroidsparts.features.actions.apps.LauncherApp
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppSnapshot
import java.util.Locale
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class AssistAppSearchTest {
    private val camera = LauncherApp(
        LauncherComponent("dev.camera", "dev.camera.Quick"), "Camera", "Quick capture",
    )
    private val music = LauncherApp(LauncherComponent("dev.music", "dev.music.Main"), "Music")
    private val snapshot = LauncherAppSnapshot(listOf(music, camera), Locale.US, 1)

    @Test fun pendingEditEmitsNoResetAndMatchingEntriesKeepIdentity() = runBlocking {
        withTimeout(5_000) {
            val worker = QueuedWorker()
            val query = MutableStateFlow("")
            val ready = Channel<AssistAppSearchResult>(Channel.UNLIMITED)
            val collection = launch { snapshot.searchForPicker(query, worker).collect { ready.send(it) } }
            try {
                val initial = ready.receive()
                assertSame(snapshot.entries, initial.apps)
                for (term in listOf("QUICK", "quick capture")) {
                    query.value = term
                    val pending = worker.next()
                    assertFalse(ready.tryReceive().isSuccess)
                    pending.run()
                    val result = ready.receive()
                    assertEquals(term, result.query)
                    assertSame(camera, result.apps.single())
                }
                query.value = ""
                val cleared = ready.receive()
                assertEquals("", cleared.query)
                assertSame(initial.apps, cleared.apps)
            } finally {
                collection.cancelAndJoin()
            }
        }
    }

    @Test fun newerQueryCancelsTheQueuedFilterBeforeItCanPublish() = runBlocking {
        withTimeout(5_000) {
            val worker = QueuedWorker()
            val results = async { snapshot.searchForPicker(flowOf("camera", "music"), worker).toList() }
            worker.next().run()
            worker.next().run()
            assertEquals(listOf(AssistAppSearchResult("music", listOf(music))), results.await())
        }
    }

    @Test fun reopeningUsesTheRestoredQueryAgainstTheNewSnapshot() = runBlocking {
        val replacement = LauncherAppSnapshot(listOf(music), Locale.US, 2)
        val restored = replacement.searchForPicker(flowOf("QUICK"), Dispatchers.Unconfined).toList()
        assertEquals(listOf(AssistAppSearchResult("QUICK", emptyList())), restored)
        assertEquals(
            listOf(AssistAppSearchResult("", replacement.entries)),
            replacement.searchForPicker(flowOf("")).toList(),
        )
    }

    private class QueuedWorker : CoroutineDispatcher() {
        private val tasks = Channel<Runnable>(Channel.UNLIMITED)

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            check(tasks.trySend(block).isSuccess)
        }

        suspend fun next(): Runnable = tasks.receive()
    }
}
