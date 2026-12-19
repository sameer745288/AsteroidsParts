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

The device-tree GPIO key uses Linux `KEY_AI` (250). `gpio-keys.kl` maps scan code 250 to Android `KEYCODE_ASSIST` (219). `AssistKeyHandler` runs in system_server through LineageOS's device key handler hook in `PhoneWindowManager.interceptKeyBeforeQueueing`. Returning `null` there stops the key before it wakes the display or reaches an app. The LineageOS 24.0 tree for this device has the hook, so no framework patch is needed. `rom/overlay` registers the handler and sets Android's own Assist press and long-press actions to none. A different base must be checked for the same hook.

The handler accepts physical devices only, drops repeats and reports through private one-way AIDL to a service that is not exported. It binds at start, on unlock, after a user switch and after a package change. If its retries run out, the next key press tries again. That press is lost and the following one works.

The key always belongs to AsteroidsParts. With Assist Key turned off, or while the app is unavailable, a press does nothing. It never opens the digital assistant as a fallback.

The app checks the system caller on every report, drops queued input on unbind and decides on one lane. The recognizer uses monotonic uptime, a 250 ms double window and a release-time long press with Android's own long-press timeout. Without a double-press action, a single press runs at release.

### System actions

An app in the background may not open other apps or press Home. `AssistKeyActions` runs these for the key inside system_server. The handler gives one instance to each connection with the app. Its AIDL has no intents, commands or key codes, only the listed actions, one exact launcher component and the three sound modes.

Each request needs all of these:

- the UID of the installed system AsteroidsParts for the connected user
- an open connection and a physical, uncanceled key release in the last 2.5 seconds, which allows one request
- the current, unlocked user with setup finished
- an awake display without a lock screen, except for apps, Wallet and Camera

From the lock screen or with the display off, apps and Wallet wake the screen and ask Android's lock screen to unlock. They open only after SystemUI reports a successful unlock, and are looked up again first. Canceling opens nothing. Camera opens in Android's secure camera mode without an unlock, like the power button gesture. The "Allow when screen is off" switch and pocket detection still apply.

| Action | Route | Locked or display off |
| --- | --- | --- |
| Flashlight, media controls | Public Android APIs in the app | Works |
| Glyph Torch | Existing Glyph controller | Works, within Glyph's own policy |
| Normal, Vibrate, Silent, Cycle through sound modes | System action, the volume panel's route. It does not switch Do Not Disturb. Refused while Do Not Disturb mutes the ringer or Flip to Glyph manages it. | Refused |
| Apps and launcher aliases | System action. The component is looked up again for the current user and must be enabled, exported and open to AsteroidsParts. | Opens after unlocking |
| Camera | System action, Android's still image camera intent | Opens the secure camera |
| Wallet | System action. Opens the wallet view or launcher entry of the default wallet app. | Opens after unlocking |
| Digital assistant | System action, `SearchManager.launchAssist` for the default assistant | Refused |
| Screenshot | System action, SystemUI's screenshot service | Refused |
| Home, Back, Recent apps | System action, the same injected navigation keys as Android's accessibility actions | Refused |
| Notification shade | System action, `StatusBarManager` | Refused |

Development builds run flashlight, Glyph Torch, media, sound modes, camera and apps from a simulated press in a foreground window. They use the public sound API, where Silent also turns on Do Not Disturb. The picker marks the other actions as unavailable there.

Haptic feedback is on by default. It plays once, after the phone accepted an action, and follows the system's vibration settings. Pocket detection blocks a gesture when the proximity sensor is covered or does not answer within 500 ms. Phones without the sensor skip it.

Both AIDL files may only gain methods and constants at the end. The handler changes only with a ROM build, while the app can be updated on its own. An updated app on an older image keeps flashlight, Glyph Torch, media and sound modes, and refuses the other actions. An older app on a newer image keeps its earlier actions.

## Product bring-up

1. Rebase the reviewed device, driver, vendor and framework changes on the new QPR2 trees. Retain original device, vendor and OTA sources as references. Check the actual board path, light HAL, any Glyph writers, kernel errors and reset-on-lease-close behavior. Keep unrelated lighting and device services in the product.
2. Import one AsteroidsParts ROM APK and one GlyphEngine APK as presigned `system_ext` applications. Use one dedicated product signer with separate UIDs. Plan and verify a data-preserving transition before replacing an installed development-signed APK. Maintain a matched rollback product. Keep both native Glyph gates off during build and policy bring-up.
3. Limit the driver permission and DAC group to GlyphEngine. The app client uses the signature-only CONTROL permission. The hardware service authenticates each request and owns the exclusive kernel lease. Confirm an unused group ID, narrow SELinux attributes and enforcing policy. See [GlyphEngine and hardware qualification](glyph-phase11.md).
4. Build the exact system-server Assist handler and Glyph lifecycle host. Verify primary/foreground user handling, package signer and UID boundaries, boot and unlock, Binder death, stale callback invalidation and permission loss. The Assist handler consumes the physical key when customization is disabled. An external keyboard's Assist key is untouched, because the handler matches the A059 scan code.
5. Verify package inventory, entries and search on the assembled product. Enable native Glyph only in an approved qualification image with verified exclusive access and fail-off behavior. Keep the legacy transport available in development until the replacement passes physical acceptance. Roll back the host, kernel/vendor ownership policy and package set together.

## Owner-controlled acceptance

- **Settings** — check both rows and neighbors, centered icons in light and dark Monet, direct navigation, Back and predictive back, search on supported Settings builds, unique entries and the production launcher list.
- **Glyph controls and playback** — check master, brightness, Quick Settings feedback, Torch dot/rays, Flip, calls, notifications, Essential ownership, progress, volume, music and audio-synchronized previews. Confirm higher-priority contention and eligible restoration.
- **Glyph lifecycle and safety** — qualify reboot, process death including loss of both sides, blocked I/O, service replacement, suspend/resume, thermal behavior, untethered battery and unrelated lights and camera. Verify electrical fail-off independently of successful writes.
- **Assist Key** — check single/double/long, exact timing edges, rapid and repeated presses, each supported action, exact app and alias execution, sound mode cycling, haptic feedback, pocket and screen-off policies, keyguard, reboot persistence, user switching, disconnection and service restart. Confirm one action per gesture and exclusive platform ownership.
- **UI responsiveness and accessibility** — check cold and warm app scroll, icon loading, search, tab transition, large text, TalkBack, reduced motion and predictive back. Use device frame timing for any refresh-rate claim.
