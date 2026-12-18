package dev.sam.asteroidsparts.features.assist

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import dev.sam.asteroidsparts.features.actions.apps.LauncherApp
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalogState
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppSnapshot
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsRepository
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.features.assist.gesture.AssistPressGesture
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistSettingsEditorTest {
    private val camera = ActionSpec.Function(BuiltInFunction.OPEN_CAMERA)
    private val wallet = ActionSpec.Function(BuiltInFunction.OPEN_WALLET)
    private val app = ActionSpec.LaunchApp(LauncherComponent("dev.example", "dev.example.CameraShortcut"))

    @Test fun immediateSaveReplacesOnlyTheSelectedGesture() = runBlocking {
        val store = FakeStore()
        val repository = AssistSettingsRepository(store)
        val editor = AssistSettingsEditor(repository, this)

        editor.assign(AssistPressGesture.SINGLE, camera)
        editor.assign(AssistPressGesture.DOUBLE, app)
        editor.assign(AssistPressGesture.LONG, wallet)
        editor.assign(AssistPressGesture.SINGLE, app)
        editor.assign(AssistPressGesture.LONG, ActionSpec.None)
        editor.assign(AssistPressGesture.DOUBLE, camera)

        val saved = repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings
        assertEquals(app, saved.single)
        assertEquals(camera, saved.double)
        assertEquals(ActionSpec.None, saved.long)
        assertEquals(6, store.transactions)
    }

    @Test fun tabChoiceHasNoWriteAndRestoresFromAssignmentOnNewVisit() = runBlocking {
        val store = FakeStore()
        val repository = AssistSettingsRepository(store)
        repository.setAction(AssistPressGesture.LONG, app)
        val saved = repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings.long

        assertEquals(AssistPickerTab.Apps, assistPickerTab(saved, null))
        assertEquals(AssistPickerTab.Functions, assistPickerTab(saved, AssistPickerTab.Functions))
        assertEquals(AssistPickerTab.Apps, assistPickerTab(saved, AssistPickerTab.Apps))
        assertEquals(AssistPickerTab.Apps, assistPickerTab(saved, null))
        assertEquals(AssistPickerTab.Functions, assistPickerTab(wallet, null))
        assertEquals(AssistPickerTab.Functions, assistPickerTab(ActionSpec.None, null))
        assertEquals(1, store.transactions)
        assertEquals(saved, repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings.long)
    }

    @Test fun failedWriteKeepsDurableSelectionAndCanBeRetried() = runBlocking {
        withTimeout(5_000) {
            val store = FakeStore()
            val repository = AssistSettingsRepository(store)
            val editor = AssistSettingsEditor(repository, this)
            repository.setAction(AssistPressGesture.SINGLE, camera)

            val blocked = CompletableDeferred<Unit>()
            store.waitForWrite = blocked
            store.failWrite = true
            editor.assign(AssistPressGesture.SINGLE, app)
            assertEquals(AssistWriteState.Saving, editor.state.value)
            assertEquals(camera, repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings.single)

            blocked.complete(Unit)
            editor.state.first { it == AssistWriteState.Failed }
            assertEquals(camera, repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings.single)

            store.failWrite = false
            editor.assign(AssistPressGesture.SINGLE, app)
            editor.state.first { it == AssistWriteState.Idle }
            assertEquals(app, repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings.single)
        }
    }

    @Test fun optionSwitchesSaveInOrderAndReportFailureWithoutChangingStoredValues() = runBlocking {
        val store = FakeStore()
        val repository = AssistSettingsRepository(store)
        val editor = AssistSettingsEditor(repository, this)
        suspend fun saved() = repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings

        editor.setScreenOffAllowed(false)
        editor.setPocketDetection(false)
        editor.setPocketDetection(true)
        assertEquals(false, saved().screenOffAllowed)
        assertEquals(true, saved().pocketDetection)

        store.failWrite = true
        editor.setPocketDetection(false)
        withTimeout(5_000) { editor.failures.first() }
        assertEquals(true, saved().pocketDetection)
    }

    @Test fun unavailableAssignedAppUsesFallbackAndCanRecoverItsAliasLabel() = runBlocking {
        val store = FakeStore()
        val repository = AssistSettingsRepository(store)
        repository.setAction(AssistPressGesture.LONG, app)
        val saved = repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings.long
        val unavailable = LauncherAppCatalogState.Ready(LauncherAppSnapshot(emptyList(), Locale.US, 0))
        assertTrue(saved is ActionSpec.LaunchApp)
        saved as ActionSpec.LaunchApp
        assertEquals("dev.example · App unavailable", saved.appLabel(unavailable) { "$it · App unavailable" })
        assertEquals(AssistPickerTab.Apps, assistPickerTab(saved, null))

        val alias = LauncherApp(app.component, "Camera", "Quick capture")
        val restored = LauncherAppCatalogState.Ready(LauncherAppSnapshot(listOf(alias), Locale.US, 1))
        assertEquals("Camera · Quick capture", saved.appLabel(restored) { error("Available alias") })
        assertEquals(app, repository.state.filterIsInstance<AssistSettingsState.Ready>().first().settings.long)
        assertEquals(1, store.transactions)
    }

    private class FakeStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        var transactions = 0
        var failWrite = false
        var waitForWrite: CompletableDeferred<Unit>? = null

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            transactions++
            waitForWrite?.await()
            if (failWrite) throw IOException("Test write failure")
            return transform(data.value).also { data.value = it }
        }
    }
}
