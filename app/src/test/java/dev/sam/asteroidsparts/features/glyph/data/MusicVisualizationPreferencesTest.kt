package dev.sam.asteroidsparts.features.glyph.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MusicVisualizationPreferencesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun defaultsMatchExistingUi() {
        assertEquals(MusicAnimationStyle.BRIGHTNESS_PULSE, GlyphSettings().musicAnimationStyle)
        assertEquals(MusicAnimationStyle.BRIGHTNESS_PULSE, MusicVisualizationPreferences.style(emptyPreferences()))
        assertFalse(GlyphSettings().musicVisualizerEnabled)
        assertEquals(MusicVisualizationMode.BEAT_TRIGGER, GlyphSettings().musicVisualizerMode)
        assertFalse(MusicVisualizationPreferences.enabled(emptyPreferences()))
        assertEquals(MusicVisualizationMode.BEAT_TRIGGER, MusicVisualizationPreferences.mode(emptyPreferences()))
    }

    @Test fun unknownStoredModeRestoresSafely() {
        val prefs = emptyPreferences().toMutablePreferences()
        prefs[stringPreferencesKey("music_visualizer_mode")] = "unknown-future-mode"
        assertEquals(MusicVisualizationMode.BEAT_TRIGGER, MusicVisualizationPreferences.mode(prefs))
    }

    @Test fun malformedStoredTypesFallBackWithoutEnablingOutput() {
        val prefs = emptyPreferences().toMutablePreferences()
        prefs[stringPreferencesKey("music_visualizer_enabled")] = "true"
        prefs[intPreferencesKey("music_visualizer_mode")] = 2
        assertFalse(MusicVisualizationPreferences.enabled(prefs))
        assertEquals(MusicVisualizationMode.BEAT_TRIGGER, MusicVisualizationPreferences.mode(prefs))
    }

    @Test fun olderInstallationsKeepTheirMusicIntentAndDefaultOnlyTheNewStyle() {
        val prefs = emptyPreferences().toMutablePreferences()
        prefs[androidx.datastore.preferences.core.booleanPreferencesKey("music_visualizer_enabled")] = true
        prefs[stringPreferencesKey("music_visualizer_mode")] = "INVERTED_BAND_INTENSITY"
        assertTrue(MusicVisualizationPreferences.enabled(prefs))
        assertEquals(MusicVisualizationMode.INVERTED_BAND_INTENSITY, MusicVisualizationPreferences.mode(prefs))
        assertEquals(MusicAnimationStyle.BRIGHTNESS_PULSE, MusicVisualizationPreferences.style(prefs))
    }

    @Test fun unknownAndWrongTypedStyleValuesRestoreSafely() {
        val prefs = emptyPreferences().toMutablePreferences()
        prefs[stringPreferencesKey("music_visualizer_animation_style")] = "future-style"
        assertEquals(MusicAnimationStyle.BRIGHTNESS_PULSE, MusicVisualizationPreferences.style(prefs))
        prefs[intPreferencesKey("music_visualizer_animation_style")] = 1
        assertEquals(MusicAnimationStyle.BRIGHTNESS_PULSE, MusicVisualizationPreferences.style(prefs))
    }

    @Test fun everyModeAndEnabledValueSurviveFileBackedDataStoreReopen() = runBlocking {
        withTimeout(10_000) {
            val file = temporary.root.resolve("music.preferences_pb")
            for (enabled in listOf(false, true)) for (mode in MusicVisualizationMode.entries) for (style in MusicAnimationStyle.entries) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
                try {
                    store.edit {
                        it[stringPreferencesKey("unrelated")] = "preserved"
                        MusicVisualizationPreferences.write(it, enabled, mode, style)
                    }
                } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
                val restoredScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                try {
                    val restored = PreferenceDataStoreFactory.create(scope = restoredScope, produceFile = { file }).data.first()
                    assertEquals(enabled, MusicVisualizationPreferences.enabled(restored))
                    assertEquals(mode, MusicVisualizationPreferences.mode(restored))
                    assertEquals(style, MusicVisualizationPreferences.style(restored))
                    assertEquals("preserved", restored[stringPreferencesKey("unrelated")])
                } finally { restoredScope.coroutineContext[Job]!!.cancelAndJoin() }
            }
        }
    }
}
