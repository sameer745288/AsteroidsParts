package dev.sam.asteroidsparts.features.assist.data

import androidx.datastore.core.DataMigration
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
        currentData.asMap()[AssistSettingsKeys.previewImported] != true

    override suspend fun migrate(currentData: Preferences): Preferences {
        val saved = readPreview()
        val updated = currentData.toMutablePreferences()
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
        updated[AssistSettingsKeys.previewImported] = true
        return updated.toPreferences()
    }

    override suspend fun cleanUp() = Unit

    private companion object {
        val previewActions = mapOf(
            AssistPressGesture.SINGLE to "action_SINGLE",
            AssistPressGesture.DOUBLE to "action_DOUBLE",
            AssistPressGesture.LONG to "action_LONG",
        )
    }
}
