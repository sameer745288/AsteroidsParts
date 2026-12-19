package dev.sam.asteroidsparts.features.glyph.data

import android.content.Context
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicVisualizationMode
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.volume.VolumeIndicatorStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class GlyphSettingsRepositoryTest {
    @Test fun migrateAndReopenSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val file = File(context.cacheDir, "$id.preferences_pb")
        val oldName = "glyph_migration_test_$id"
        val old = context.getSharedPreferences(oldName, Context.MODE_PRIVATE)
        check(old.edit().putString("charging_strip", "RIGHT").commit())
        val expected = GlyphSettings(
            schedule = dev.sam.asteroidsparts.features.glyph.schedule.GlyphSchedule(true, 1380, 375, 65),
            volumeIndicatorStyle = VolumeIndicatorStyle.ROUNDED_FILL,
            musicAnimationStyle = MusicAnimationStyle.PROGRESS_FILL,
            musicVisualizerEnabled = true, musicVisualizerMode = MusicVisualizationMode.INVERTED_BAND_INTENSITY,
            enabled = false, brightnessLevel = 8, batterySaver = true,
            flipToGlyphEnabled = true, flipAnimationEnabled = true,
            flipPattern = "Default", flipRingerMode = FlipRingerMode.VIBRATE,
            callEnabled = true, callPattern = "Ripple", callReversed = true, callSync = false,
            appCalls = mapOf("com.whatsapp" to AppCallRule(true, "Anna", true)),
            contactCalls = mapOf("test-lookup-key" to ContactCallRule("Dolphin", true)),
            notificationEnabled = true, notificationSync = false, notificationReversed = true,
            notificationApps = mapOf("org.example.messages" to AppNotificationRule(true, "Sharp", true,
                mapOf("direct" to ChannelNotificationRule(true, "Custom", true), "quiet" to ChannelNotificationRule(false))),
                "org.example.mail" to AppNotificationRule(true)),
            notificationChannels = mapOf("org.example.messages" to mapOf("direct" to "Direct messages", "quiet" to "Quiet")),
            notificationPattern = "Sharp",
            essentialRules = listOf(EssentialNotificationRule("rule-1", "Important mail", listOf("org.example.mail"), listOf("urgent")),
                EssentialNotificationRule("rule-2", "Messages", listOf("org.example.messages"))),
            essentialTimeout = EssentialNotificationTimeout.MINUTES_5,
            chargingEnabled = true, chargingShakeEnabled = false, chargingStrip = GlyphStrip.RIGHT,
            chargingDirection = GlyphFillDirection.REVERSE,
            progressStrip = GlyphStrip.LOWER_LEFT,
            progressDirection = GlyphFillDirection.FORWARD,
            progressEnabled = true, mediaProgressEnabled = true, mediaProgressApps = setOf("org.example.player"), volumeIndicatorEnabled = true,
        )
        suspend fun runRepository(block: suspend (GlyphSettingsRepository) -> Unit) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val store = PreferenceDataStoreFactory.create(
                    migrations = listOf(SharedPreferencesMigration(context, oldName, setOf("charging_strip"))),
                    scope = scope,
                    produceFile = { file },
                )
                block(GlyphSettingsRepository(store, scope))
            } finally {
                scope.coroutineContext[Job]!!.cancelAndJoin()
            }
        }
        try {
            runRepository { repo ->
                val ready = withTimeout(10_000) {
                    repo.state.filterIsInstance<GlyphSettingsState.Ready>().first().settings
                }
                assertEquals(GlyphSettings(chargingStrip = GlyphStrip.RIGHT), ready)
                // Later unrelated transactions must preserve this independent new preference.
                repo.submit { it.copy(volumeIndicatorStyle = VolumeIndicatorStyle.ROUNDED_FILL) }
                assertEquals(0, (repo.state.value as GlyphSettingsState.Ready).introVersion)
                repo.completeIntro(1) // Every later settings write must leave this alone.
                repo.submit { it.copy(enabled = false) }
                repo.submit { it.copy(brightnessLevel = 1) }
                repo.submit { it.copy(brightnessLevel = 8) }
                repo.submit { it.copy(batterySaver = true) }
                repo.submit { it.copy(flipToGlyphEnabled = true) }
                repo.submit { it.copy(flipAnimationEnabled = true) }
                repo.submit { it.copy(flipPattern = "Default", flipRingerMode = FlipRingerMode.VIBRATE, notificationPattern = "Sharp") }
                repo.submit { it.copy(callEnabled = true, callPattern = "Ripple", callReversed = true, callSync = false) }
                repo.submit { it.copy(appCalls = it.appCalls + ("com.whatsapp" to AppCallRule(true, "Anna", true))) }
                repo.submit { it.copy(contactCalls = it.contactCalls + ("test-lookup-key" to ContactCallRule("Dolphin", true))) }
                repo.submit { it.copy(notificationEnabled = true, notificationSync = false, notificationReversed = true) }
                repo.submit { it.copy(notificationApps = expected.notificationApps) }
                repo.submit { it.copy(essentialRules = expected.essentialRules) }
                repo.submit { it.copy(essentialTimeout = expected.essentialTimeout) }
                repo.recordNotificationChannels(listOf(
                    ObservedNotificationChannel("org.example.messages", "direct", "Direct messages"),
                    ObservedNotificationChannel("org.example.messages", "quiet", "Quiet")))
                repo.submit { it.copy(schedule = expected.schedule) }
                repo.submit { it.copy(chargingEnabled = true, chargingShakeEnabled = false) }
                repo.submit { it.copy(chargingDirection = GlyphFillDirection.REVERSE) }
                repo.submit { it.copy(progressStrip = GlyphStrip.LOWER_LEFT) }
                repo.submit { it.copy(progressDirection = GlyphFillDirection.REVERSE) }
                repo.submit { it.copy(progressDirection = GlyphFillDirection.FORWARD) }
                repo.submit { it.copy(progressEnabled = true) }
                repo.submit { it.copy(mediaProgressEnabled = true, mediaProgressApps = expected.mediaProgressApps) }
                repo.submit { it.copy(musicVisualizerEnabled = true) }
                repo.submit { it.copy(musicAnimationStyle = MusicAnimationStyle.PROGRESS_FILL) }
                repo.submit { it.copy(musicVisualizerMode = MusicVisualizationMode.INVERTED_BAND_INTENSITY) }
                repo.submit { it.copy(volumeIndicatorStyle = VolumeIndicatorStyle.FRACTIONAL_FILL) }
                repo.submit { it.copy(volumeIndicatorEnabled = true) }
                repo.submit { it.copy(volumeIndicatorStyle = VolumeIndicatorStyle.ROUNDED_FILL) }
                withTimeout(10_000) {
                    repo.state.filterIsInstance<GlyphSettingsState.Ready>().first { it.settings == expected }
                }
                assertFalse(old.contains("charging_strip"))
            }
            runRepository { repo ->
                val restored = withTimeout(10_000) {
                    repo.state.filterIsInstance<GlyphSettingsState.Ready>().first()
                }
                assertEquals(expected, restored.settings)
                assertEquals(1, restored.introVersion)
            }
        } finally {
            context.deleteSharedPreferences(oldName)
            file.delete()
        }
    }
}
