# Glyph runtime controller

The DataStore repository stores user intent. `GlyphController` combines it with
Android's current `PowerManager.isPowerSaveMode` to produce a process-scoped
runtime policy. No settings in Clover are changed.

- Unavailable settings or a disabled master switch block ordinary playback.
- Glyph battery saver blocks ordinary playback only while Android Battery Saver
  is active; it does not change the saved master switch.
- The saved brightness level (1–8) is selected at output acquisition, rather
  than taken from a potentially stale Activity parameter.
- Any effective policy change, including brightness, cancels the active request.
  The caller can request a new preview; interrupted playback is not resumed.
- A single mutex serializes output sessions until engine cleanup and transport
  unbinding complete. Queued requests recheck policy after acquiring it.
- Debug diagnostics deliberately bypass policy to probe raw output, but share
  the same mutex. They are not part of release builds.

The controller lives independently of individual Activity instances, but this
is not a persistent Android service. Preview playback remains foreground-only;
background event detection, priority/preemption, schedule restrictions, QS
integration and privileged native transport are subsequent milestones. The
existing ROM's GlyphAdapter can impose its own additional brightness or policy
restrictions in debug builds. Release previews remain visual-only until native
ROM integration.
