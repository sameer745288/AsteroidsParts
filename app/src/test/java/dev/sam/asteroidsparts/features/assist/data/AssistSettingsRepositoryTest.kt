package dev.sam.asteroidsparts.features.assist.data

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import dev.sam.asteroidsparts.features.assist.gesture.AssistPressGesture
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AssistSettingsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun cleanStoreStartsDisabledWithoutImplicitPreviewAssignments() = runBlocking {
        withStore(settingsFile(), AssistPreviewMigration { emptyMap<String, Any>() }) { store ->
            assertEquals(AssistSettings(), AssistSettingsRepository(store).ready())
            assertTrue(store.data.first()[AssistSettingsKeys.previewImported] == true)
        }
    }

    @Test fun settingsSurviveReopenAndReplacingOneKindDoesNotAffectOtherGestures() = runBlocking {
        val file = settingsFile()
        withStore(file) { store ->
            val repository = AssistSettingsRepository(store)
            repository.setEnabled(true)
            repository.setAction(AssistPressGesture.SINGLE, APP)
            repository.setAction(AssistPressGesture.DOUBLE, ActionSpec.None)
            repository.setAction(AssistPressGesture.LONG, CAMERA)
            repository.setAction(AssistPressGesture.SINGLE, WALLET)
            repository.setAction(AssistPressGesture.SINGLE, APP)
        }
        withStore(file) { store ->
            val restored = AssistSettingsRepository(store).ready()
            assertEquals(AssistSettings(true, APP, ActionSpec.None, CAMERA), restored)
            assertEquals(APP, restored.assignment(AssistPressGesture.SINGLE))
        }
    }

    @Test fun finishingTheTourIsRememberedAndTouchesNoSetting() = runBlocking {
        val file = settingsFile()
        withStore(file) { store ->
            val repository = AssistSettingsRepository(store)
            repository.setEnabled(true)
            repository.setAction(AssistPressGesture.LONG, APP)
            val before = repository.ready()
            assertEquals(0, repository.tourVersion.first())
            val keys = store.data.first().asMap().keys
            repository.completeTour(1)
            assertEquals(before, repository.ready())
            assertEquals(setOf(AssistSettingsKeys.tourVersion), store.data.first().asMap().keys - keys)
        }
        withStore(file) { store ->
            val repository = AssistSettingsRepository(store)
            assertEquals(1, repository.tourVersion.first())
            assertEquals(APP, repository.ready().long)
        }
    }

    @Test fun anUnreadableStoreHasNoTourVersion() = runBlocking {
        val broken = object : DataStore<Preferences> {
            override val data = flow<Preferences> { throw IOException("unreadable") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = throw IOException()
        }
        assertEquals(null, AssistSettingsRepository(broken).tourVersion.first())
    }

    @Test fun concurrentWritesPreserveUnrelatedKeysAndGestureAssignments() = runBlocking {
        withStore(settingsFile()) { store ->
            val unknownKey = stringPreferencesKey("future_value")
            store.edit { it[unknownKey] = "keep" }
            val repo = AssistSettingsRepository(store)
            val start = CompletableDeferred<Unit>()
            val operations: List<suspend () -> Unit> = listOf(
                { repo.setEnabled(true) },
                { repo.setAction(AssistPressGesture.SINGLE, WALLET) },
                { repo.setAction(AssistPressGesture.DOUBLE, APP) },
                { repo.setAction(AssistPressGesture.LONG, ASSISTANT) },
            )
            val writes = operations.map { operation ->
                async(Dispatchers.Default) {
                    start.await()
                    operation()
                }
            }
            start.complete(Unit)
            for (write in writes) write.await()
            assertEquals(AssistSettings(true, WALLET, APP, ASSISTANT), repo.ready())
            assertEquals("keep", store.data.first()[unknownKey])
        }
    }

    @Test fun givenCollectorSeesLoadingThenDurableEdits() = runBlocking {
        withTimeout(5_000) {
            withStore(settingsFile()) { store ->
                val repository = AssistSettingsRepository(store)
                val observed = Channel<AssistSettingsState>(Channel.UNLIMITED)
                val subscription = launch { repository.state.collect { observed.send(it) } }
                try {
                    assertEquals(AssistSettingsState.Loading, observed.receive())
                    assertEquals(AssistSettingsState.Ready(AssistSettings()), observed.receive())
                    repository.setAction(AssistPressGesture.LONG, CAMERA)
                    assertEquals(AssistSettingsState.Ready(AssistSettings(long = CAMERA)), observed.receive())
                    repository.setEnabled(true)
                    assertEquals(AssistSettingsState.Ready(AssistSettings(enabled = true, long = CAMERA)),
                        observed.receive())
                } finally {
                    subscription.cancelAndJoin()
                }
            }
        }
    }

    @Test fun malformedAndFutureValuesDoNotClearOtherFieldsWhenReadOrEdited() = runBlocking {
        withStore(settingsFile()) { store ->
            val single = AssistSettingsKeys.action(AssistPressGesture.SINGLE)
            val double = AssistSettingsKeys.action(AssistPressGesture.DOUBLE)
            val future = "function:future_app_action"
            store.edit {
                it[stringPreferencesKey(AssistSettingsKeys.enabled.name)] = "invalid_boolean"
                it[single] = future
                it[double] = "app:/missing.package.Component"
            }
            val repo = AssistSettingsRepository(store)
            assertEquals(AssistSettings(), repo.ready())
            repo.setAction(AssistPressGesture.LONG, APP)
            assertEquals(AssistSettings(long = APP), repo.ready())
            assertEquals(future, store.data.first()[single])
            assertEquals("app:/missing.package.Component", store.data.first()[double])
        }
    }

    @Test fun previewMigrationImportsExplicitWalletCameraAssistantAndMasterSwitch() = runBlocking {
        val savedPreview = mapOf(
            "enabled" to true,
            "action_SINGLE" to "WALLET",
            "action_DOUBLE" to "CAMERA",
            "action_LONG" to "ASSISTANT",
            "option_HAPTICS" to false,
        )
        val file = settingsFile()
        withStore(file, AssistPreviewMigration { savedPreview }) { store ->
            assertEquals(AssistSettings(true, WALLET, CAMERA, ASSISTANT), AssistSettingsRepository(store).ready())
            assertFalse("option_HAPTICS" in store.data.first().asMap().keys.map { it.name })
            assertEquals("WALLET", savedPreview["action_SINGLE"])
        }
        withStore(file, AssistPreviewMigration { error("Already imported") }) { store ->
            assertEquals(AssistSettings(true, WALLET, CAMERA, ASSISTANT), AssistSettingsRepository(store).ready())
        }
    }

    @Test fun migrationPreservesNewerTargetValuesAndExplicitNone() = runBlocking {
        val file = settingsFile()
        withStore(file) { store ->
            val repository = AssistSettingsRepository(store)
            repository.setEnabled(false)
            repository.setAction(AssistPressGesture.SINGLE, APP)
        }
        val savedPreview = mapOf("enabled" to true, "action_SINGLE" to "WALLET", "action_DOUBLE" to "NONE")
        withStore(file, AssistPreviewMigration { savedPreview }) { store ->
            assertEquals(AssistSettings(single = APP), AssistSettingsRepository(store).ready())
            assertEquals("none", store.data.first()[AssistSettingsKeys.action(AssistPressGesture.DOUBLE)])
        }
    }

    @Test fun migrationIgnoresCorruptPreviewFieldsWithoutDroppingKnownChoices() = runBlocking {
        val savedPreview = mapOf("enabled" to "invalid", "action_SINGLE" to 12,
            "action_DOUBLE" to "unknown", "action_LONG" to "ASSISTANT")
        withStore(settingsFile(), AssistPreviewMigration { savedPreview }) { store ->
            assertEquals(AssistSettings(long = ASSISTANT), AssistSettingsRepository(store).ready())
            val keys = store.data.first()
            assertFalse(AssistSettingsKeys.action(AssistPressGesture.SINGLE) in keys)
            assertFalse(AssistSettingsKeys.action(AssistPressGesture.DOUBLE) in keys)
        }
    }

    @Test fun optionsPersistIndependentlyAndInvalidTypesUseDefaults() = runBlocking {
        val file = settingsFile()
        withStore(file) { store ->
            val repository = AssistSettingsRepository(store)
            repository.setAction(AssistPressGesture.SINGLE, APP)
            repository.setPocketDetection(false)
            repository.setScreenOffAllowed(false)
            repository.setPocketDetection(true)
        }
        withStore(file) { store ->
            val repository = AssistSettingsRepository(store)
            assertEquals(AssistSettings(single = APP, screenOffAllowed = false), repository.ready())
            store.edit { it[stringPreferencesKey(AssistSettingsKeys.screenOffAllowed.name)] = "invalid" }
            assertEquals(AssistSettings(single = APP), repository.ready())
        }
    }

    @Test fun hapticChoiceAndCycleAssignmentSurviveARestart() = runBlocking {
        val cycle = ActionSpec.Function(BuiltInFunction.RINGER_CYCLE)
        val file = settingsFile()
        withStore(file) { store ->
            val repository = AssistSettingsRepository(store)
            assertTrue(repository.ready().hapticFeedback)
            repository.setHapticFeedback(false)
            for (gesture in AssistPressGesture.entries) repository.setAction(gesture, cycle)
        }
        withStore(file) { store ->
            assertEquals(AssistSettings(single = cycle, double = cycle, long = cycle, hapticFeedback = false),
                AssistSettingsRepository(store).ready())
        }
    }

    @Test fun optionsMigrateAfterAssignmentsWereAlreadyImportedWithoutReplayingThem() = runBlocking {
        val file = settingsFile()
        withStore(file) { store ->
            store.edit { it[AssistSettingsKeys.previewImported] = true }
            AssistSettingsRepository(store).setAction(AssistPressGesture.SINGLE, APP)
        }
        val savedPreview = mapOf("enabled" to true, "action_DOUBLE" to "WALLET",
            "option_POCKET" to false, "option_SCREEN_OFF" to false, "option_HAPTICS" to false)
        val expected = AssistSettings(single = APP, pocketDetection = false, screenOffAllowed = false)
        withStore(file, AssistPreviewMigration { savedPreview }) { store ->
            val repository = AssistSettingsRepository(store)
            assertEquals(expected, repository.ready())
            assertFalse("option_HAPTICS" in store.data.first().asMap().keys.map { it.name })
            repository.setPocketDetection(true)
        }
        withStore(file, AssistPreviewMigration { error("Already imported") }) { store ->
            assertEquals(expected.copy(pocketDetection = true), AssistSettingsRepository(store).ready())
        }
    }

    @Test fun readFailureProducesUnavailableRatherThanReadyDefaults() = runBlocking {
        val store = object : DataStore<Preferences> {
            override val data = flow<Preferences> { throw IOException("read failure") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                error("No write expected")
        }
        assertEquals(
            listOf(AssistSettingsState.Loading, AssistSettingsState.Unavailable),
            AssistSettingsRepository(store).state.toList(),
        )
    }

    private fun settingsFile() = File(folder.root, "assist_settings.preferences_pb")

    private suspend fun AssistSettingsRepository.ready(): AssistSettings =
        state.filterIsInstance<AssistSettingsState.Ready>().first().settings

    private suspend fun withStore(
        file: File,
        vararg migrations: DataMigration<Preferences>,
        block: suspend (DataStore<Preferences>) -> Unit,
    ) {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(
                scope = scope,
                migrations = migrations.toList(),
                produceFile = { file },
            )
            block(store)
        } finally {
            job.cancelAndJoin()
        }
    }

    private companion object {
        val APP = ActionSpec.LaunchApp(LauncherComponent("dev.example", "dev.example.LauncherAlias"))
        val WALLET = ActionSpec.Function(BuiltInFunction.OPEN_WALLET)
        val CAMERA = ActionSpec.Function(BuiltInFunction.OPEN_CAMERA)
        val ASSISTANT = ActionSpec.Function(BuiltInFunction.DIGITAL_ASSISTANT)
    }
}
