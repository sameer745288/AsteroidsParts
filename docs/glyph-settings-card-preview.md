# Settings-card preview (Phase 4A)

The call, contact, third-party call, notification, per-app/per-channel notification
and Flip to Glyph cards use the same 36-channel engine and source resolver as the
animation picker. The play button on the card is the only preview control on these pages.
The approved card layout and static idle illustration remain unchanged.

Playback requires a resumed activity, stops on pause/disposal or when the master
switch is disabled, and uses the shared preview mutex for hardware ownership.
The debug adapter remains subject to Clover's brightness and service behavior;
release builds still render without hardware. Sound, actual call/notification/flip
events, and persistent settings are not connected by this change.

Charging/progress, music/audio and overview awakening remain separate work.
The reference phone3a animation configuration and frame conversion disagree with
its preview grouping for the first 31 channels; verify the individual physical
zones before using generated progress frames. Audio generation is not a CSV preview.

Test on a phone with GlyphAdapter: play and stop each parent card, switch patterns,
reverse playback, open a picker while playing, press Home, return, and verify that
no physical LEDs remain active from a previous preview. For Flip to Glyph, test
Default and the selected notification pattern in both directions.
