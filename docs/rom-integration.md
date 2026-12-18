# AsteroidsParts ROM integration

The target is Nothing Phone (3a), `asteroids`, model A059, on the Android 17 QPR2 product. The application build and an assembled ROM have separate validation requirements. Owner acceptance on the matched device is a third checkpoint.

## Settings and build variants

The ROM APK publishes two localized, direct activity aliases through the Settings homepage `IA_SETTINGS` extension. The destination activities retain their native Android windows, existing Compose Material 3 Expressive screens and Monet colors. Both icons are 24dp monochrome vectors. Settings applies its circular container, foreground tint and background color.

| Entry | Summary | Settings reference placement |
| --- | --- | --- |
| Glyph interface | Options for Glyph lights | Existing personalization group and order `-255`. Connected devices → Glyph interface → Apps. |
| Assist key | Customize single, double and long press | Proposed system-information group and order `-15`. Battery → System → Assist key → About phone. |

The Glyph hardware gate is independent of entry discovery. Verify relative order, icon appearance, native search and back navigation with the exact product overlays. The existing legacy Glyph and Assist entry owners must be retired in the same candidate product that publishes the replacement rows. The Android Settings implementation controls external tile indexing. [QPR2 reference homepage](https://github.com/LineageOS/android_packages_apps_Settings/blob/lineage-24.2/res/xml/top_level_settings.xml) · [Reference icon and tile handling](https://github.com/LineageOS/android_packages_apps_Settings/blob/lineage-24.2/src/com/android/settings/dashboard/DashboardFeatureProviderImpl.java)

| Artifact | Build | Surface |
| --- | --- | --- |
| Development | `./gradlew :app:assembleDebug` | Dashboard, diagnostic activities and simulated Assist input. Defaults to visual Glyph preview. |
| Legacy development | `./gradlew :app:assembleDebug -PlegacyGlyphBridge=true` | Developer-only physical adapter on compatible legacy ROMs. |
| Standalone visual | `./gradlew :app:assembleRelease` | Launcher dashboard for visual development previews. |
| ROM pair | `./gradlew :app:assembleRom :glyphengine:assembleRelease` | Two Settings entries, the three Glyph tiles, required services and gated native Glyph transport. |

## Assist Key input and action support

The device-tree GPIO key uses Linux `KEY_AI` (250). The vendor key layout maps scan code 250 to Android `KEYCODE_ASSIST` (219). The proposed system-server handler claims the complete physical sequence before generic Assist recognition, filters repeats and virtual input, then reports through private one-way AIDL. AsteroidsParts uses a non-exported service, validates the system caller on every report, drops queued input on unbind and serializes decisions on the main lane. The recognizer uses monotonic uptime, a 250 ms double window and release-time long press. The Android host reads the platform long-press timeout, normally 500 ms.

The public LineageOS 24.2 framework reference at `008444ab4b0b846a884dcbe6de97d8d5cd4e7451` has Android's generic Assist policy. The device-key-handler hook assumed by the candidate device integration must be present in the chosen product revision and run before generic Assist handling. The device overlay and library alone cannot intercept presses on that public reference. [QPR2 reference input policy](https://github.com/LineageOS/android_frameworks_base/blob/008444ab4b0b846a884dcbe6de97d8d5cd4e7451/services/core/java/com/android/server/policy/PhoneWindowManager.java) · [Android KeyEvent](https://developer.android.com/reference/android/view/KeyEvent#KEYCODE_ASSIST)

| Capability | Current route and policy |
| --- | --- |
| Rear flashlight and media controls | Public Android APIs. Allowed while locked or asleep if input policy and user state permit. |
| Glyph Torch | Shared Glyph controller and runtime policy. Physical output requires an eligible transport. |
| Ringer modes | Public audio API on an awake, unlocked display. Applicable DND and Flip ringer restrictions still apply. |
| Camera and exact app/alias launch | Foreground Activity route with awake, unlocked display checks. Available for debug simulation, with exact launcher revalidation for app assignments. The bound ROM service has no foreground Activity or system launch broker. |
| Wallet, assistant, screenshot, Home, Back and Recents | Deferred typed assignments. The picker identifies these functions as unavailable and retains existing saved values. |
| Notification shade | No production action is exposed. A future implementation requires the target SystemUI route. |

Pocket detection and screen-off use are the runtime-backed options. A covered proximity sensor or a timed-out reading blocks the gesture. A duplicate Down cannot substitute a different reading for the accepted press.

For ROM-only actions, verify the platform's real launch, Wallet, assistant, screenshot and navigation surfaces on the target revision. Use a private, typed system-side route with an explicit action allowlist, authenticated current-user session, bounded gesture validity and a final display/keyguard check. For app launch, re-resolve the exact stored launcher component in the active user and let the framework enforce background-start policy. Keep arbitrary intents, injected keys, shell, cross-user launch, and permission grants outside that interface.

## Product bring-up

1. Rebase the reviewed device, driver, vendor and framework changes on the new QPR2 trees. Retain original device, vendor and OTA sources as references. Check the actual board path, light HAL, any Glyph writers, kernel errors and reset-on-lease-close behavior. Keep unrelated lighting and device services in the product.
2. Import one AsteroidsParts ROM APK and one GlyphEngine APK as presigned `system_ext` applications. Use one dedicated product signer with separate UIDs. Plan and verify a data-preserving transition before replacing an installed development-signed APK. Maintain a matched rollback product. Keep both native Glyph gates off during build and policy bring-up.
3. Limit the driver permission and DAC group to GlyphEngine. The app client uses the signature-only CONTROL permission. The hardware service authenticates each request and owns the exclusive kernel lease. Confirm an unused group ID, narrow SELinux attributes and enforcing policy. See [GlyphEngine and hardware qualification](glyph-phase11.md).
4. Build the exact system-server Assist handler and Glyph lifecycle host. Verify primary/foreground user handling, package signer and UID boundaries, boot and unlock, Binder death, stale callback invalidation and permission loss. The current Assist handler proposal consumes the physical key when customization is disabled. Verify that behavior and the treatment of external keyboard Assist against the intended product policy.
5. Verify package inventory, entries and search on the assembled product. Enable native Glyph only in an approved qualification image with verified exclusive access and fail-off behavior. Keep the legacy transport available in development until the replacement passes physical acceptance. Roll back the host, kernel/vendor ownership policy and package set together.

## Owner-controlled acceptance

- **Settings** — check both rows and neighbors, centered icons in light and dark Monet, direct navigation, Back and predictive back, search on supported Settings builds, unique entries and the production launcher list.
- **Glyph controls and playback** — check master, brightness, Quick Settings feedback, Torch dot/rays, Flip, calls, notifications, Essential ownership, progress, volume, music and audio-synchronized previews. Confirm higher-priority contention and eligible restoration.
- **Glyph lifecycle and safety** — qualify reboot, process death including loss of both sides, blocked I/O, service replacement, suspend/resume, thermal behavior, untethered battery and unrelated lights and camera. Verify electrical fail-off independently of successful writes.
- **Assist Key** — check single/double/long, exact timing edges, rapid and repeated presses, each supported action, exact app and alias execution after the ROM route is integrated, pocket and screen-off policies, keyguard, reboot persistence, user switching, disconnection and service restart. Confirm one action per gesture and exclusive platform ownership.
- **UI responsiveness and accessibility** — check cold and warm app scroll, icon loading, search, tab transition, large text, TalkBack, reduced motion and predictive back. Use device frame timing for any refresh-rate claim.
