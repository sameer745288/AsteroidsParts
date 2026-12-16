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
- Provisional 60-second elapsed-realtime development timeout (including call gaps),
  no new wake lock or repeating frame generation. Policy block, transport
  invalidation, exhausted retries or explicit off clears the request. It does not
  automatically restart after those events. Timeout delivery/cleanup may be delayed
  by suspend, blocked IO or process death, particularly on the legacy bridge.
- UI state describes the request, not a physical LED acknowledgement. Continuous
  illumination, thermal limits, fail-off and screen-off behavior require hardware
  qualification before production activation. Both native activation gates remain off.
