package dev.sam.asteroidsparts.features.glyph.data

import androidx.datastore.preferences.core.*
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.volume.VolumeIndicatorStyle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VolumeIndicatorPreferencesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun missingStyleDefaultsToExistingFractionalBehaviorWithoutChangingIntent() {
        assertEquals(VolumeIndicatorStyle.FRACTIONAL_FILL, GlyphSettings().volumeIndicatorStyle)
        val prefs = mutablePreferencesOf(booleanPreferencesKey("volume_indicator_enabled") to true)
        assertEquals(VolumeIndicatorStyle.FRACTIONAL_FILL, VolumeIndicatorPreferences.style(prefs))
        assertTrue(prefs[booleanPreferencesKey("volume_indicator_enabled")]!!)
    }

    @Test fun unknownAndWrongTypedStyleValuesFallBackSafely() {
        val prefs = emptyPreferences().toMutablePreferences()
        prefs[stringPreferencesKey("volume_indicator_style")] = "future"
        assertEquals(VolumeIndicatorStyle.FRACTIONAL_FILL, VolumeIndicatorPreferences.style(prefs))
        prefs[intPreferencesKey("volume_indicator_style")] = 1
        assertEquals(VolumeIndicatorStyle.FRACTIONAL_FILL, VolumeIndicatorPreferences.style(prefs))
    }

    @Test fun styleCodecPreservesEnableAndOtherFeaturePreferences() {
        val prefs = mutablePreferencesOf(booleanPreferencesKey("volume_indicator_enabled") to false,
            stringPreferencesKey("progress_strip") to "LOWER_LEFT", stringPreferencesKey("music_visualizer_animation_style") to "PROGRESS_FILL")
        VolumeIndicatorPreferences.write(prefs, VolumeIndicatorStyle.ROUNDED_FILL)
        assertFalse(prefs[booleanPreferencesKey("volume_indicator_enabled")]!!)
        assertEquals("LOWER_LEFT", prefs[stringPreferencesKey("progress_strip")])
        assertEquals(MusicAnimationStyle.PROGRESS_FILL, MusicVisualizationPreferences.style(prefs))
        prefs[booleanPreferencesKey("volume_indicator_enabled")] = true
        assertEquals(VolumeIndicatorStyle.ROUNDED_FILL, VolumeIndicatorPreferences.style(prefs))
    }

    @Test fun bothStylesSurviveRealDataStoreReopenWithIndependentEnableValues() = runBlocking {
        withTimeout(10000) {
            val file = temporary.root.resolve("volume.preferences_pb")
            for (style in VolumeIndicatorStyle.entries) for (enabled in listOf(false, true)) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                try {
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }).edit {
                        it[booleanPreferencesKey("volume_indicator_enabled")] = enabled
                        it[stringPreferencesKey("unrelated")] = "preserved"
                        VolumeIndicatorPreferences.write(it, style)
                    }
                } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
                val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                try {
                    val saved = PreferenceDataStoreFactory.create(scope = reopenedScope, produceFile = { file }).data.first()
                    assertEquals(style, VolumeIndicatorPreferences.style(saved))
                    assertEquals(enabled, saved[booleanPreferencesKey("volume_indicator_enabled")])
                    assertEquals("preserved", saved[stringPreferencesKey("unrelated")])
                } finally { reopenedScope.coroutineContext[Job]!!.cancelAndJoin() }
            }
        }
    }
}
