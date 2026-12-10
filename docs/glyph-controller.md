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
  The caller can request a new preview; interrupted temporary playback is not resumed.
  Persistent output is independently reconciled against the latest policy.
- A single mutex serializes output sessions until engine cleanup and transport
  unbinding complete. Queued requests recheck policy after acquiring it.
- Incoming calls reserve output across repeated cycles, preempting lower-priority playback after identity resolution and runtime policy checks. Ordinary previews are rejected and automatic charging/flip requests are skipped while the reservation is active. Interrupted previews do not resume. The mutex remains held until cleanup finishes.
- Debug diagnostics deliberately bypass policy to probe raw output, but share
  the same coordinator and call preemption. They are not part of release builds.

The controller lives independently of individual Activity instances, but this
is not a persistent Android service. Preview playback remains foreground-only;
background event monitors are hosted by debug services; more granular feature priorities, schedule restrictions, QS integration and privileged native transport remain subsequent milestones. The
existing ROM's GlyphAdapter can impose its own additional brightness or policy
restrictions in debug builds. Release previews remain visual-only until native
ROM integration.

## Persistent output ownership

- Persistent sources publish immutable desired frames, or null to remove their request.
  Essential Notifications has precedence over the debug test source. A zero frame removes a request.
- One process-scoped collector holds the transport session only when policy allows output,
  no call reservation exists and no temporary request is admitted.
- Temporary playback and raw diagnostics suspend persistent output; automatic requests
  skip busy temporary output but can interrupt persistent output. Session cleanup completes
  before the next owner acquires the hardware mutex.
- Changes to a source or policy during temporary playback are not replayed as stale frames.
  The latest eligible frame and brightness are selected after temporary playback or the
  full call reservation ends. Policy blocks clear persistent output; re-enabling policy
  restores only an outstanding request.
- The debug bridge retains the binding during persistent output. A disconnected adapter
  cancels the active session; failed/unavailable sessions are logged and retried only on
  an effective desired-output change. Release remains visual-only.
- The debug diagnostics test holds one channel for up to 30 seconds and clears it on
  cancellation or activity destruction. Long-running physical output, adapter wake-lock
  behavior and production sysfs ownership still require device validation.
