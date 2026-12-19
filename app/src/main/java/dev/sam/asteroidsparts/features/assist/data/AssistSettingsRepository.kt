package dev.sam.asteroidsparts.features.assist.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.ActionSpecCodec
import dev.sam.asteroidsparts.features.assist.gesture.AssistPressGesture
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

internal data class AssistSettings(
    val enabled: Boolean = false,
    val single: ActionSpec = ActionSpec.None,
    val double: ActionSpec = ActionSpec.None,
    val long: ActionSpec = ActionSpec.None,
    val pocketDetection: Boolean = true,
    val screenOffAllowed: Boolean = true,
    val hapticFeedback: Boolean = true,
) {
    fun assignment(gesture: AssistPressGesture): ActionSpec = when (gesture) {
        AssistPressGesture.SINGLE -> single
        AssistPressGesture.DOUBLE -> double
        AssistPressGesture.LONG -> long
    }
}

internal sealed interface AssistSettingsState {
    data object Loading : AssistSettingsState
    data class Ready(val settings: AssistSettings) : AssistSettingsState
    data object Unavailable : AssistSettingsState
}

internal object AssistSettingsKeys {
    val enabled = booleanPreferencesKey("enabled")
    val previewImported = booleanPreferencesKey("preview_imported_v1")
    val optionsImported = booleanPreferencesKey("preview_options_imported_v1")
    val pocketDetection = booleanPreferencesKey("pocket_detection")
    val screenOffAllowed = booleanPreferencesKey("screen_off_allowed")
    val hapticFeedback = booleanPreferencesKey("haptic_feedback")
    val tourVersion = intPreferencesKey("assist_tour_version")
    private val single = stringPreferencesKey("single_action")
    private val double = stringPreferencesKey("double_action")
    private val long = stringPreferencesKey("long_action")

    fun action(gesture: AssistPressGesture): Preferences.Key<String> = when (gesture) {
        AssistPressGesture.SINGLE -> single
        AssistPressGesture.DOUBLE -> double
        AssistPressGesture.LONG -> long
    }
}

private val Context.assistDataStore by preferencesDataStore(
    name = "assist_settings",
    produceMigrations = { context ->
        listOf(AssistPreviewMigration {
            context.getSharedPreferences("assist_ui_preview", Context.MODE_PRIVATE).all
        })
    },
)

/** Uses field-specific transactions so an app assignment and a switch change can arrive independently. */
internal class AssistSettingsRepository(private val store: DataStore<Preferences>) {
    val state: Flow<AssistSettingsState> = store.data
        .map<Preferences, AssistSettingsState> { preferences ->
            val values = preferences.asMap()
            fun read(gesture: AssistPressGesture) =
                ActionSpecCodec.decode(values[AssistSettingsKeys.action(gesture)] as? String)

            AssistSettingsState.Ready(AssistSettings(
                enabled = values[AssistSettingsKeys.enabled] as? Boolean ?: false,
                single = read(AssistPressGesture.SINGLE),
                double = read(AssistPressGesture.DOUBLE),
                long = read(AssistPressGesture.LONG),
                pocketDetection = values[AssistSettingsKeys.pocketDetection] as? Boolean ?: true,
                screenOffAllowed = values[AssistSettingsKeys.screenOffAllowed] as? Boolean ?: true,
                hapticFeedback = values[AssistSettingsKeys.hapticFeedback] as? Boolean ?: true,
            ))
        }
        .distinctUntilChanged()
        .onStart { emit(AssistSettingsState.Loading) }
        .catch { error ->
            if (error is IOException) emit(AssistSettingsState.Unavailable) else throw error
        }

    /**
     * The newest Assist Key tour this user finished, 0 for none. Kept apart from [state] because it
     * isn't a setting. Null when the store can't be read, so a broken store never shows the tour.
     */
    val tourVersion: Flow<Int?> = store.data
        .map<Preferences, Int?> { it.asMap()[AssistSettingsKeys.tourVersion] as? Int ?: 0 }
        .distinctUntilChanged()
        .catch { error -> if (error is IOException) emit(null) else throw error }

    suspend fun completeTour(version: Int) {
        store.edit { it[AssistSettingsKeys.tourVersion] = version }
    }

    suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[AssistSettingsKeys.enabled] = enabled }
    }

    suspend fun setPocketDetection(enabled: Boolean) {
        store.edit { it[AssistSettingsKeys.pocketDetection] = enabled }
    }

    suspend fun setScreenOffAllowed(allowed: Boolean) {
        store.edit { it[AssistSettingsKeys.screenOffAllowed] = allowed }
    }

    suspend fun setHapticFeedback(enabled: Boolean) {
        store.edit { it[AssistSettingsKeys.hapticFeedback] = enabled }
    }

    suspend fun setAction(gesture: AssistPressGesture, action: ActionSpec) {
        store.edit { it[AssistSettingsKeys.action(gesture)] = ActionSpecCodec.encode(action) }
    }

    companion object {
        fun get(context: Context) = AssistSettingsRepository(context.applicationContext.assistDataStore)
    }
}
