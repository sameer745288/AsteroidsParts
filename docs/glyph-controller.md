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

The controller lives independently of individual Activity instances. AsteroidsParts
keeps policy, priorities and playback decisions in the client process. The gated
ROM transport sends frames to [GlyphEngine](glyph-phase11.md) over authenticated
private AIDL. GlyphEngine manages the kernel-backed lease and physical cleanup.
Default debug and standalone release use visual previews. Only explicit legacy
debug builds use the ROM's GlyphAdapter, which can impose additional brightness
and policy restrictions.

## Persistent output ownership

- Persistent sources publish immutable desired frames, or null to remove their request.
  Essential Notifications has precedence over the debug test source. A zero frame removes a request.
- One process-scoped collector holds the transport session only when policy allows output,
  no call reservation exists and no temporary request is admitted.
- Except while Glyph Torch is requested, temporary playback and raw diagnostics suspend persistent output; automatic requests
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

## Glyph Torch (Phase 12A)

- Long-press the overview phone illustration or use the Quick Settings tile to
  toggle one process-local request. The tile retains the custom Torch vector.
  Normal taps replay the awakening when Torch is not requested. The overview
  shows a short status message on request transitions and a visual-only animated
  glow for active Torch. No preferences or boot restoration. Visual builds
  simulate the request without physical writes and identify preview-only output.
- Priority: calls > Torch > temporary playback > Essential Notifications > volume >
  notification progress > media progress > music > persistent diagnostics. An
  incoming call suspends Torch; it can resume only within its original deadline.
  Torch preempts temporary playback and discards stale music samples.
- A uniform 36-channel 4095 frame uses the saved global brightness exactly once
  in the shared transport. Brightness changes do not renew the deadline.
- ROM builds announce the Torch state on `content://dev.sam.asteroidsparts.glyphtorch/state`.
  Holders of `STATUS_BAR_SERVICE`, such as SystemUI, can read it with the call `state`
  and end the request with `off`. They can not turn it on.
- Provisional 60-second elapsed-realtime development timeout (including call gaps),
  no new wake lock or repeating frame generation. Policy block, transport
  invalidation, exhausted retries or explicit off clears the request. It does not
  automatically restart after those events. Timeout delivery/cleanup may be delayed
  by suspend, blocked IO or process death, particularly on the legacy bridge.
- UI state describes the request, not a physical LED acknowledgement. Continuous
  illumination, thermal limits, fail-off and screen-off behavior require hardware
  qualification before production activation. Both native activation gates remain off.

## Flip to Glyph Quick Settings (Phase 12C.1)

- The Flip to Glyph tile reads and atomically toggles the same durable
  `flipToGlyphEnabled` preference as the settings page. It does not change
  the master switch, animation assignment, ringer mode or other features.
- The active tile represents saved intent, including when the master switch,
  schedule or Battery Saver blocks execution. Its subtitle reports that pause;
  either saved state remains editable. Unavailable settings cannot be toggled.
- Tile observation is scoped to SystemUI listening, and unchanged tile states
  are suppressed. Long-press opens Flip settings when SystemUI supplies the
  Flip tile component, otherwise the Glyph overview.
  The tile neither starts a monitoring service nor requests sensor permissions;
  actual Flip detection still requires the existing runtime/legacy monitor host.
- Flip posture detection retains previous coordinates without allocating a
  sample array. Only effective Flip configuration changes reset posture and
  ringer ownership. Notification patterns affect Flip only when its animation
  is enabled and explicitly inherits the notification pattern. No thresholds,
  sampling rates, wake locks or hardware arbitration changed.

### Tile icons and deferred motion

- Torch off retains the center dot; on adds four rays. Paused Torch keeps
  its requested-on icon with the existing Paused subtitle. Flip uses the
  original Glyph silhouette and two circular arrows with solid tips.
- The native Torch and Flip animation resources are retained for QPR2, but
  custom tiles currently publish only static final-state icons. Physical
  testing on the legacy ROM found missing or late animation playback.
  No animation settlement callbacks or additional timed tile updates remain.
  SystemUI still controls its normal state/tint transitions.
- Master tile suppresses identical presentations. No hardware behavior changes.

### Tile responsiveness follow-up

- Master and Flip use the same ordered repository queue, with a targeted atomic
  boolean edit instead of serializing all settings. A pending tap displays
  Saving immediately; repeated taps for that preference are ignored until the
  write completes. Confirmed state remains authoritative, and failures clear
  pending feedback. Torch publishes its current coordinator state immediately.
- Original outer strokes and inner shapes are retained; inner symbols are
  scaled by 12% about the center for small-size legibility.
  Subtitle-only updates keep the current icon; identical presentations are
  suppressed. No polling or per-frame updates.
- A Torch tap received while settings are loading can wait up to 750 ms for
  readiness; current runtime policy is checked before execution. Timeout,
  settings read failure or a second startup tap cancels the pending request.
- On the legacy ROM, removing redundant Paranoid Glyph and Dolby tiles from
  the panel substantially improved responsiveness during physical testing.
  Custom tile binding contention is strongly suspected; the exact ROM binding
  policy has not been verified. Preserve Dolby compatibility and review
  native tile animation and binding behavior during QPR2 integration.
