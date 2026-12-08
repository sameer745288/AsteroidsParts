# Glyph settings — Phase 5A

`GlyphSettingsRepository` is a single application-process instance backed by
Preferences DataStore (`glyph_settings.preferences_pb`). `GlyphSettings` is an
immutable model for saved user intent, distinct from actual hardware state.
Activities observe the same `StateFlow`; UI edits are queued in submission order
in an application-scoped coroutine and committed as transactional field updates.
The repository exposes a suspending update operation for future service clients.

Persisted preferences: master enable, brightness (1–8, default 3), battery saver,
Flip to Glyph enable, charging enable, charging strip, independent charging and
progress fill directions, and progress/media/volume switches. Both settings routes
share one configuration. Forward is the existing channel order; Reverse mirrors
channel order inside the chosen strip, not the animation timeline. Progress uses
its existing right strip; volume preview direction is unchanged. Existing `glyph_indicator_settings/charging_strip` is
migrated using DataStore's SharedPreferencesMigration. Invalid brightness and
strip values restore to the original UI defaults. Loading/read errors are shown
before opening the settings UI; a read I/O failure is retried rather than silently
replacing user preferences. A failed UI write is logged and reported to the user.

Other feature settings, demo contacts/apps, schedules and editor drafts still use
the existing session mechanism. Old session values are not migrated: they were
intentionally temporary. This phase does not change Clover's settings, access
sysfs, start background services, enforce battery saver, or add a Quick Settings
tile. Physical previews still use the debug transport where available.

## Verification

- `./gradlew :app:testDebugUnitTest :app:installDebug`
- `./gradlew :app:connectedDebugAndroidTest` with the phone attached (includes
  isolated DataStore migration, queued edits and reopen tests).
- Change the persisted settings, leave Glyph, reopen, and force-stop/relaunch. Verify
  values persist and charging previews still target the selected strip.
- Choose Reverse in Charging, Forward in Progress; verify each preview grows
  from its chosen end and the two settings survive reopening. Repeat with each
  charging strip. Verify volume playback is unchanged.
- Rapidly change brightness, then navigate immediately; verify the final level
  and unrelated switches are preserved. Test with the system still enforcing.
