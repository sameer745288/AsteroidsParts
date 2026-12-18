# GlyphEngine for A059

The Android builds are ready for integration work. Physical activation is gated. An APK alone cannot establish exclusive ownership, confirm a successful I²C transfer or guarantee cleanup after the writer dies.

```text
AsteroidsParts → authenticated private AIDL → GlyphEngine
              → kernel-backed exclusive hardware lease → AW20036 driver
```

## Build targets

| Task | Result |
| --- | --- |
| :app:assembleDebug | Visual by default. Only an explicit -PlegacyGlyphBridge=true build may use the old debug adapter. |
| :app:assembleRelease | Standalone visual transport. |
| :app:assembleRom | Native Settings entries and non-debug runtime. Physical Glyph transport is gated off by default. |
| :glyphengine:assembleRelease | GlyphEngine hardware service. Application disabled in the manifest. |

Build the ROM pair together with `./gradlew :app:assembleRom :glyphengine:assembleRelease`. The unsigned outputs are `app/build/outputs/apk/rom/app-rom-unsigned.apk` and `glyphengine/build/outputs/apk/release/glyphengine-release-unsigned.apk`.

Both ROM APKs require the same dedicated product signer and separate application UIDs. Neither requests the system UID. The product image must contain both apps, the feature `dev.sam.asteroidsparts.GLYPH_HOST`, the client's `glyph_rom_enabled` resource and an enabled GlyphEngine application. The system user must be unlocked and in the foreground on Asteroids / A059. Keep both gates disabled until the product has exclusive ownership and an authorized migration plan.

The controller remains responsible for saved intent, power, scheduling and priorities. The ROM host binds the non-exported GlyphRuntimeService for the unlocked primary user. No application boot receiver starts a foreground service. Charging, Flip, cellular and volume registrations follow settings. Notification access stays user-controlled and hosts VoIP, alerts, Essential, transfers and media sessions. Music needs a visible start with audio permission and runs as a stoppable nonsticky foreground service. The volume adapter still needs confirmation of the product's broadcast delivery. User switch, permission and package events require validation on the actual image. Last unbind invalidates the runtime generation, cancels its settings collector and removes the monitor, broadcast and AppOps registrations without waiting for service destruction. A subsequent bind creates a fresh scope. Music capture is stopped, not automatically restarted.

The ROM-only `GlyphSettingsEntry` alias uses the existing Settings personalization position. Entry discovery is independent of the native hardware gate. The ROM variant omits the dashboard and retains the Quick Settings tile preferences route. See [Settings placement and product integration](rom-integration.md) for the paired Assist entry, duplicate removal and acceptance procedure. The committed aliases supersede the earlier private Settings manifest proposal.

## Session contract

The ROM client `dev.sam.asteroidsparts` explicitly binds to `dev.sam.glyphengine/.GlyphEngineService`. Both modules compile `app/src/rom/aidl/dev/sam/glyphengine/IGlyphEngine.aidl` for protocol v2. The Binder descriptor is `dev.sam.glyphengine.IGlyphEngine`. Deploy matching versions of the client, service and framework host together.

The signature permission `dev.sam.glyphengine.CONTROL` protects binding. GlyphEngine checks the client's package, unique UID, image status and signing relationship, then verifies the Binder caller UID on each transaction. Only GlyphEngine requests the separate signature permission `dev.sam.glyphengine.DRIVER` for dedicated DAC group assignment. No client-supplied node, register or shell command crosses this boundary.

`GlyphSessionOwner` holds `/dev/aw20036_lease` across native writes, zeroing and cleanup. An unavailable lease prevents hardware access, including cold recovery. The paired kernel must restrict the two sysfs stores to the holder and assert reset on final close. This kernel contract still requires product validation.

One fresh token per playback, protocol v2 with a fixed 36-element AIDL array. Acquire links client death and requires successful initial blanking on a cold or failed driver. The owner serializes writes, release and recovery. Old tokens cannot release a newer lease. The application sends 36 raw integers in logical order with a brightness level of 1–8. The writer computes floor(raw × ceiling / 4095) once, using ceilings 31, 62, 93, 124, 155, 186, 217, 255. Upper-left, right and lower-left occupy 0–19, 20–30 and 31–35. The reference driver performs the physical permutation. A single complete ASCII write contains 36 decimal bytes separated by single spaces. Mode 1 selects active. The existing one-second refresh on writes is a software policy. No idle refresh timer runs.

Persistent output uses one serial consumer and one conflated pending frame. A new lease starts with an empty operating-mode cache. A generation change rebuilds the session and duplicate cache. Unchanged eligible output can return after bounded retry exhaustion. Music waits for fresh input and volume retains its original elapsed-time deadline. Schedule deadlines are checked again after binding. The ROM host must deliver `dev.sam.glyphengine.RESET` with the CONTROL permission on verified resets. Screen wake is a conservative reconciliation opportunity and does not observe every resume.

Release, unbind and client death attempt zero output. The owner also retires its binding on shutdown or user backgrounding. After uncertain cleanup, the client keeps the original binding for one recovery attempt. It can wait up to two seconds for Android to reconnect a dead writer. The replacement clears only cold or faulted idle state under the same session lock. A late recovery cannot overwrite a newer lease. The timeout bounds the connection wait only. Hardware IO can still block. A failed clear blocks handoff until a fresh clear succeeds. A blocked kernel call retains exclusivity. Binder death cannot guarantee blanking when the writer itself dies. Require a verified lower-level fail-off contract before deployment. A full-length sysfs return alone is insufficient evidence of electrical success.

## Integration gates

Verify the pinned kernel, board overlay, effective DAC, enforcing SELinux labels, HAL and every alternative writer. Retire competing paths atomically. Restrict the writer to operating_mode and frame_brightness. Keep unrelated lights functional. Verify reset delivery, abandoned output cleanup, boot, unlock, consent loss and rollback against the matching product before enabling. Preserve development installations and signing identities. No device test should uninstall the configured application.
