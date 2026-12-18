package dev.sam.asteroidsparts.features.assist.data

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.ActionSpecCodec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.assist.gesture.AssistPressGesture

/** Imports only stored preview choices and keeps the original preferences for the UI cutover. */
internal class AssistPreviewMigration(
    private val readPreview: () -> Map<String, *>,
) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) =
        currentData.asMap()[AssistSettingsKeys.previewImported] != true ||
            currentData.asMap()[AssistSettingsKeys.optionsImported] != true

    override suspend fun migrate(currentData: Preferences): Preferences {
        val saved = readPreview()
        val updated = currentData.toMutablePreferences()
        if (currentData.asMap()[AssistSettingsKeys.previewImported] != true) {
            importAssignments(saved, currentData, updated)
            updated[AssistSettingsKeys.previewImported] = true
        }
        // Options gained a backend after the assignments, so they carry their own marker.
        if (currentData.asMap()[AssistSettingsKeys.optionsImported] != true) {
            for ((key, previewKey) in previewOptions) {
                if (key !in currentData) (saved[previewKey] as? Boolean)?.let { updated[key] = it }
            }
            updated[AssistSettingsKeys.optionsImported] = true
        }
        return updated.toPreferences()
    }

    private fun importAssignments(saved: Map<String, *>, currentData: Preferences, updated: MutablePreferences) {
        if (AssistSettingsKeys.enabled !in currentData) {
            (saved["enabled"] as? Boolean)?.let { updated[AssistSettingsKeys.enabled] = it }
        }
        for ((gesture, previewKey) in previewActions) {
            val key = AssistSettingsKeys.action(gesture)
            if (key in currentData) continue
            val action = when (saved[previewKey]) {
                "WALLET" -> ActionSpec.Function(BuiltInFunction.OPEN_WALLET)
                "CAMERA" -> ActionSpec.Function(BuiltInFunction.OPEN_CAMERA)
                "ASSISTANT" -> ActionSpec.Function(BuiltInFunction.DIGITAL_ASSISTANT)
                "NONE" -> ActionSpec.None
                else -> continue
            }
            updated[key] = ActionSpecCodec.encode(action)
        }
    }

    override suspend fun cleanUp() = Unit

    private companion object {
        val previewActions = mapOf(
            AssistPressGesture.SINGLE to "action_SINGLE",
            AssistPressGesture.DOUBLE to "action_DOUBLE",
            AssistPressGesture.LONG to "action_LONG",
        )
        val previewOptions = mapOf(
            AssistSettingsKeys.pocketDetection to "option_POCKET",
            AssistSettingsKeys.screenOffAllowed to "option_SCREEN_OFF",
        )
    }
}
