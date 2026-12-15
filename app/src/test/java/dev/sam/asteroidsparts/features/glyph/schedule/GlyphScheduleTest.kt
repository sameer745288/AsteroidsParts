package dev.sam.asteroidsparts.features.glyph.schedule

import dev.sam.asteroidsparts.features.glyph.controller.*
import dev.sam.asteroidsparts.features.glyph.data.*
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class GlyphScheduleTest {
    private val monday = GlyphSchedule(true, 600, 720, 1)
    private fun GlyphSchedule.at(iso: String, zone: String = "UTC") =
        evaluate(Clock.fixed(Instant.parse(iso), ZoneId.of(zone)))

    @Test fun exactEndpointsAndNextWeek() {
        assertEquals(ScheduleStatus(false, Instant.parse("2026-12-14T10:00:00Z")), monday.at("2026-12-14T09:59:59Z"))
        assertEquals(ScheduleStatus(true, Instant.parse("2026-12-14T12:00:00Z")), monday.at("2026-12-14T10:00:00Z"))
        assertEquals(ScheduleStatus(false, Instant.parse("2026-12-21T10:00:00Z")), monday.at("2026-12-14T12:00:00Z"))
    }

    @Test fun overnightUsesPreviousDayIncludingSunday() {
        val night = GlyphSchedule(true, 1380, 420, 65)
        assertTrue(night.at("2026-12-14T06:59:59Z").paused)
        assertTrue(night.at("2026-12-15T06:59:59Z").paused)
        assertFalse(night.at("2026-12-15T07:00:00Z").paused)
        assertFalse(night.at("2026-12-16T04:00:00Z").paused)
    }

    @Test fun disabledInvalidAndDamagedPreferences() {
        for (schedule in listOf(GlyphSchedule(), monday.copy(days = 0), monday.copy(start = 720),
            GlyphSchedule.restore(true, -1, 420, 127), GlyphSchedule.restore(true, 1, null, 1),
            GlyphSchedule.restore(true, 1, 2, 128))) {
            assertEquals(ScheduleStatus(), schedule.at("2026-12-14T10:01:00Z"))
        }
        assertEquals(monday, GlyphSchedule.restore(true, 600, 720, 1))
    }

    @Test fun clockReversalZoneAndLateCallbackUseCurrentInstant() {
        assertTrue(monday.at("2026-12-14T11:00:00Z").paused)
        assertFalse(monday.at("2026-12-14T11:00:00Z", "Asia/Kolkata").paused)
        assertFalse(monday.at("2026-12-14T09:00:00Z").paused)
        assertFalse(monday.at("2026-12-14T13:00:00Z").paused)
    }

    @Test fun gapClampsAndSkipsCollapsedWindow() {
        val spring = GlyphSchedule(true, 150, 210, 64)
        assertEquals(Instant.parse("2026-03-08T07:00:00Z"),
            spring.at("2026-03-08T06:59:00Z", "America/New_York").next)
        assertEquals(Instant.parse("2026-03-15T06:30:00Z"),
            spring.copy(end = 160).at("2026-03-08T06:59:00Z", "America/New_York").next)
    }

    @Test fun overlapUsesFirstOccurrence() {
        val fall = GlyphSchedule(true, 75, 105, 64)
        assertTrue(fall.at("2026-11-01T05:30:00Z", "America/New_York").paused)
        assertFalse(fall.at("2026-11-01T06:30:00Z", "America/New_York").paused)
    }

    @Test fun restrictionsDoNotMutateMasterAndTileReflectsIntent() {
        val settings = GlyphSettings(schedule = monday, batterySaver = true)
        val saved = GlyphSettingsState.Ready(settings)
        assertEquals("Paused by schedule", tileSubtitle(saved, GlyphRuntimePolicy.evaluate(settings, false, true)))
        assertEquals("Battery Saver", tileSubtitle(saved, GlyphRuntimePolicy.evaluate(settings, true, false)))
        assertEquals("On", tileSubtitle(saved, GlyphRuntimePolicy.evaluate(settings, false, false)))
        assertEquals("Off", tileSubtitle(GlyphSettingsState.Ready(settings.copy(enabled = false)), GlyphRuntimePolicy.Blocked.SCHEDULE))
        assertEquals("Loading…", tileSubtitle(GlyphSettingsState.Loading, GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE))
        assertEquals("Unavailable", tileSubtitle(GlyphSettingsState.Unavailable, GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE))
    }

    @Test fun tileToggleChangesOnlyMasterAndUsesLatestState() {
        val saved = GlyphSettings(schedule = monday, batterySaver = true, brightnessLevel = 7)
        assertEquals(saved.copy(enabled = false), toggleMaster(saved))
        assertEquals(saved, toggleMaster(toggleMaster(saved)))
    }

    @Test fun interruptedCallClearsAndDoesNotRestartOnResume() = runBlocking {
        withTimeout(5000) {
            val state = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val owner = GlyphPlaybackCoordinator(state)
            val started = CompletableDeferred<Unit>()
            var cleared = 0
            val call = async {
                owner.withCallPriority {
                    owner.playCall {
                        try { started.complete(Unit); awaitCancellation() }
                        finally { cleared++ }
                    }
                }
            }
            started.await()
            state.value = GlyphRuntimePolicy.Blocked.SCHEDULE
            assertEquals(GlyphPlaybackResult.PolicyChanged, call.await())
            state.value = GlyphRuntimePolicy.Allowed(3)
            assertEquals(1, cleared)
        }
    }

    @Test fun delayedBoundaryCheckedAtAdmissionEvenForCalls() = runBlocking {
        val state = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
        val owner = GlyphPlaybackCoordinator(state, checkDeadline = { state.value = GlyphRuntimePolicy.Blocked.SCHEDULE })
        val blocked = GlyphPlaybackResult.Blocked(GlyphRuntimePolicy.Blocked.SCHEDULE)
        assertEquals(blocked, owner.tryPlay { fail() })
        state.value = GlyphRuntimePolicy.Allowed(3)
        assertEquals(blocked, owner.withCallPriority { owner.playCall { fail() } })
        assertEquals(GlyphPlaybackResult.Completed, owner.playDiagnostic { })
    }

    @Test fun pauseClearsAndRestoresOnlyCurrentPersistentState() = runBlocking {
        withTimeout(5000) {
            val state = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Allowed(3))
            val owner = GlyphPlaybackCoordinator(state)
            val events = Channel<Int>(Channel.UNLIMITED)
            val job = launch {
                owner.maintainPersistentOutput({ throw it }) { frames ->
                    try {
                        events.send(frames.first().frame.copyChannels()[0])
                        awaitCancellation()
                    } finally { events.trySend(0) }
                }
            }
            owner.setPersistentFrame(GlyphPersistentSource.VOLUME_INDICATOR, GlyphFrame.uniform(1))
            assertEquals(1, events.receive())
            state.value = GlyphRuntimePolicy.Blocked.SCHEDULE
            assertEquals(0, events.receive())
            owner.setPersistentFrame(GlyphPersistentSource.NOTIFICATION_PROGRESS, GlyphFrame.uniform(2))
            owner.setPersistentFrame(GlyphPersistentSource.VOLUME_INDICATOR, GlyphFrame.uniform(3))
            owner.setPersistentFrame(GlyphPersistentSource.MUSIC_VISUALIZATION, GlyphFrame.uniform(4))
            state.value = GlyphRuntimePolicy.Allowed(3)
            assertEquals(2, events.receive())
            job.cancelAndJoin()
        }
    }
}
