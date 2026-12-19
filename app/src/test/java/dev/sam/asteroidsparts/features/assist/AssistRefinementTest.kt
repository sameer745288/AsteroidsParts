package dev.sam.asteroidsparts.features.assist

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import dev.sam.asteroidsparts.features.actions.apps.LauncherApp
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppSnapshot
import dev.sam.asteroidsparts.features.actions.apps.launcherIconSize
import dev.sam.asteroidsparts.features.assist.data.AssistSettings
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsKeys
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsRepository
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.features.assist.gesture.AssistPressGesture
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistRefinementTest {
    private val store = ControlledStore()
    private val repository = AssistSettingsRepository(store)
    private val initial = AssistSettings()
    private val alias = LauncherComponent("dev.example", "dev.example.Shortcut")

    @Test fun rapidTapsBeforeRecompositionConflateToLatestIntent() = runBlocking {
        withTimeout(5_000) {
            val editor = AssistSettingsEditor(repository, this)
            val first = store.blockNext()
            editor.toggleMaster(initial)
            assertTrue(editor.read().enabled)
            repeat(99) { editor.toggleMaster(initial) }
            assertFalse(editor.read().enabled)
            assertEquals(listOf(true), store.attempts)
            first.complete(true)
            store.finished.first { it == 2 }
            assertEquals(listOf(true, false), store.attempts)
            assertEquals(false, store.data.value[AssistSettingsKeys.enabled])
            assertFalse(editor.read().enabled)
        }
    }

    @Test fun earlierCommitCannotOverwriteANewerPreviewDuringActivityHandoff() = runBlocking {
        withTimeout(5_000) {
            val master = AssistMasterSwitch()
            val previous = AssistSettingsEditor(repository, this, master)
            val current = AssistSettingsEditor(repository, this, master)
            val first = store.blockNext()
            previous.toggleMaster(initial)
            val second = store.blockNext()
            current.toggleMaster(current.read())
            val emitted = mutableListOf<Boolean>()
            val collector = launch {
                current.settings.filterIsInstance<AssistSettingsState.Ready>().collect {
                    emitted.add(it.settings.enabled)
                }
            }
            current.read()
            first.complete(true)
            store.finished.first { it == 1 }
            assertTrue(store.data.value[AssistSettingsKeys.enabled] == true)
            assertFalse(current.read().enabled)
            second.complete(true)
            store.finished.first { it == 2 }
            assertFalse(current.read().enabled)
            collector.cancelAndJoin()
            assertTrue(emitted.isNotEmpty() && emitted.none { it })
        }
    }

    @Test fun staleFailureDoesNotUndoNewOnOffOnRequestOrReportAnError() = runBlocking {
        withTimeout(5_000) {
            val editor = AssistSettingsEditor(repository, this)
            val failure = async(start = CoroutineStart.UNDISPATCHED) { editor.failures.first() }
            val first = store.blockNext()
            repeat(3) { editor.toggleMaster(initial) }
            first.complete(false)
            store.finished.first { it == 2 }
            assertTrue(editor.read().enabled)
            assertTrue(store.data.value[AssistSettingsKeys.enabled] == true)
            assertEquals(listOf(true, true), store.attempts)
            assertFalse(failure.isCompleted)
            failure.cancelAndJoin()
        }
    }

    @Test fun latestFailureRollsBackToLastCommitAndCanRetry() = runBlocking {
        withTimeout(5_000) {
            val editor = AssistSettingsEditor(repository, this)
            val first = store.blockNext()
            editor.toggleMaster(initial)
            val second = store.blockNext()
            editor.toggleMaster(editor.read())
            first.complete(true)
            store.finished.first { it == 1 }
            assertFalse(editor.read().enabled)
            second.complete(false)
            editor.failures.first()
            assertTrue(editor.read().enabled)
            editor.toggleMaster(editor.read())
            assertFalse(editor.read().enabled)
            assertEquals(false, store.data.value[AssistSettingsKeys.enabled])
        }
    }

    @Test fun switchingSegmentsAndTogglingMasterPreserveAllAssignments() = runBlocking {
        withTimeout(5_000) {
            val editor = AssistSettingsEditor(repository, this)
            val actions = listOf(ActionSpec.Function(BuiltInFunction.OPEN_CAMERA),
                ActionSpec.LaunchApp(alias), ActionSpec.Function(BuiltInFunction.OPEN_WALLET))
            AssistPressGesture.entries.zip(actions).forEach { (gesture, action) ->
                editor.assign(gesture, action)
                AssistPickerTab.entries.forEach { assertEquals(it, assistPickerTab(action, it)) }
                assertEquals(if (action is ActionSpec.LaunchApp) AssistPickerTab.Apps else AssistPickerTab.Functions,
                    assistPickerTab(action, null))
            }
            val saved = editor.read()
            editor.toggleMaster(saved)
            assertEquals(saved.copy(enabled = true), editor.read())
            assertEquals(actions, AssistPressGesture.entries.map(saved::assignment))
            assertEquals(4, store.attempts.size)
        }
    }

    @Test fun functionsAppearExactlyOnceWithDistinctIconsAndNoExtraAction() {
        val rows = assistFunctions.values.flatten()
        assertEquals(AssistCategory.entries, assistFunctions.keys.toList())
        assertEquals(listOf(5, 3, 4, 6), assistFunctions.values.map { it.size })
        assertEquals(listOf(ActionSpec.None) + BuiltInFunction.entries.map { ActionSpec.Function(it) },
            rows.map { it.first })
        assertEquals(rows.size, rows.map { it.second.icon }.distinct().size)
    }

    @Test fun availabilityFollowsWhatTheBuildCanRun() {
        val systemOnly = setOf(BuiltInFunction.OPEN_WALLET, BuiltInFunction.SCREENSHOT,
            BuiltInFunction.DIGITAL_ASSISTANT, BuiltInFunction.HOME, BuiltInFunction.BACK,
            BuiltInFunction.RECENTS, BuiltInFunction.NOTIFICATION_SHADE)
        val choices = assistFunctions.values.flatten().map { it.first }
        fun unavailable(system: Boolean, foreground: Boolean) = choices
            .filterNot { it.isAvailable(system, foreground) }
            .map { (it as ActionSpec.Function).function }.toSet()
        assertEquals(emptySet<BuiltInFunction>(), unavailable(system = true, foreground = false))
        assertEquals(systemOnly, unavailable(system = false, foreground = true))
        assertEquals(systemOnly + BuiltInFunction.OPEN_CAMERA, unavailable(system = false, foreground = false))
        assertTrue(ActionSpec.LaunchApp(alias).isAvailable(systemActions = false, foregroundLaunch = false))
    }

    @Test fun sameVisibleQueryFindsAliasesAfterReopeningAndClearingRestoresAll() {
        val match = LauncherApp(alias, "Camera", "Quick capture")
        val camera = LauncherApp(LauncherComponent("dev.example", "dev.example.Camera"), "Camera")
        val snapshot = LauncherAppSnapshot(listOf(match, camera), Locale.US, 1)
        val query = "  QUICK "
        assertEquals(listOf(match), snapshot.search(query))
        assertEquals(snapshot.entries, snapshot.search(""))
        assertEquals(listOf(match), snapshot.search(query))
        assertTrue(LauncherAppSnapshot(listOf(camera), Locale.US, 2).search(query).isEmpty())
    }

    @Test fun legacyAndAdaptiveIconDimensionsStayBoundedWithoutStretching() {
        assertEquals(192 to 192, launcherIconSize(432, 432, 192))
        assertEquals(96 to 48, launcherIconSize(400, 200, 96))
        assertEquals(48 to 96, launcherIconSize(200, 400, 96))
        assertEquals(96 to 96, launcherIconSize(-1, -1, 96))
        assertEquals(1 to 96, launcherIconSize(1, 500, 96))
    }

    private suspend fun AssistSettingsEditor.read() =
        settings.filterIsInstance<AssistSettingsState.Ready>().first().settings

    private class ControlledStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        val attempts = mutableListOf<Boolean?>()
        val finished = MutableStateFlow(0)
        private var next: CompletableDeferred<Boolean>? = null

        fun blockNext() = CompletableDeferred<Boolean>().also { next = it }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val updated = transform(data.value)
            attempts.add(updated[AssistSettingsKeys.enabled])
            val gate = next
            next = null
            try {
                if (gate?.await() == false) throw IOException("Failed transaction")
                data.value = updated
                return updated
            } finally {
                finished.value++
            }
        }
    }
}
