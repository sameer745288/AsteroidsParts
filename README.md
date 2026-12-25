# AsteroidsParts

**Glyph Interface and Assist Key for the Nothing Phone (3a), built into LineageOS.**

AsteroidsParts is an independently developed Kotlin app for the Nothing Phone (3a), codename `asteroids`, model A059. It runs on Android 17 with LineageOS 24.0 and adds two pages to Settings: **Glyph interface** and **Assist key**. It has its own light backend, GlyphEngine, so it does not need Nothing's Glyph apps.

The interface is Material 3 with the colors of your wallpaper, predictive back and live previews of the phone's lights and key.

> [!NOTE]
> The ROM has to include AsteroidsParts. It needs GlyphEngine, a kernel driver change, SELinux rules and a key handler, so installing the APK on another ROM is not enough. Stock Nothing OS and other models are not supported. The Phone (3a) Pro, model A059P, is accepted from version 1.0.1, but its lights are not tested yet.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/asteroidsparts.png" width="200" alt="AsteroidsParts"><br>AsteroidsParts</td>
    <td align="center"><img src="docs/screenshots/glyph-interface.png" width="200" alt="Glyph interface"><br>Glyph interface</td>
    <td align="center"><img src="docs/screenshots/glyph-calls.png" width="200" alt="Calls"><br>Calls</td>
    <td align="center"><img src="docs/screenshots/assist-key.png" width="200" alt="Assist key"><br>Assist key</td>
  </tr>
</table>

<details>
<summary>More of the Glyph interface</summary>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/glyph-personalization.png" width="200" alt="Personalization"><br>Personalization</td>
    <td align="center"><img src="docs/screenshots/glyph-notifications.png" width="200" alt="Notifications"><br>Notifications</td>
    <td align="center"><img src="docs/screenshots/glyph-flip.png" width="200" alt="Flip to Glyph"><br>Flip to Glyph</td>
    <td align="center"><img src="docs/screenshots/glyph-charging.png" width="200" alt="Charging"><br>Charging</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/glyph-progress.png" width="200" alt="Progress"><br>Progress</td>
    <td align="center"><img src="docs/screenshots/glyph-music.png" width="200" alt="Music & audio"><br>Music & audio</td>
    <td align="center"><img src="docs/screenshots/glyph-schedule.png" width="200" alt="Schedule"><br>Schedule</td>
    <td align="center"><img src="docs/screenshots/glyph-auto-generator.png" width="200" alt="Auto Generator"><br>Auto Generator</td>
  </tr>
</table>

</details>

<details>
<summary>More of the Assist key</summary>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/assist-key-off.png" width="200" alt="Turned off"><br>Turned off</td>
    <td align="center"><img src="docs/screenshots/assist-key-functions.png" width="200" alt="Functions"><br>Functions</td>
    <td align="center"><img src="docs/screenshots/assist-key-apps.png" width="200" alt="Apps"><br>Apps</td>
  </tr>
</table>

</details>

<details>
<summary>The tours</summary>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/glyph-tour-1.png" width="200" alt="Glyph tour, page 1"><br>Glyph tour, page 1</td>
    <td align="center"><img src="docs/screenshots/glyph-tour-2.png" width="200" alt="Glyph tour, page 2"><br>Glyph tour, page 2</td>
    <td align="center"><img src="docs/screenshots/glyph-tour-3.png" width="200" alt="Glyph tour, page 3"><br>Glyph tour, page 3</td>
    <td align="center"><img src="docs/screenshots/glyph-tour-4.png" width="200" alt="Glyph tour, page 4"><br>Glyph tour, page 4</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/glyph-tour-5.png" width="200" alt="Glyph tour, page 5"><br>Glyph tour, page 5</td>
    <td align="center"><img src="docs/screenshots/glyph-tour-6.png" width="200" alt="Glyph tour, page 6"><br>Glyph tour, page 6</td>
    <td align="center"><img src="docs/screenshots/assist-key-tour-1.png" width="200" alt="Assist key tour, page 1"><br>Assist key tour, page 1</td>
    <td align="center"><img src="docs/screenshots/assist-key-tour-2.png" width="200" alt="Assist key tour, page 2"><br>Assist key tour, page 2</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/assist-key-tour-3.png" width="200" alt="Assist key tour, page 3"><br>Assist key tour, page 3</td>
    <td align="center"><img src="docs/screenshots/assist-key-tour-4.png" width="200" alt="Assist key tour, page 4"><br>Assist key tour, page 4</td>
    <td align="center"><img src="docs/screenshots/assist-key-tour-5.png" width="200" alt="Assist key tour, page 5"><br>Assist key tour, page 5</td>
    <td align="center"><img src="docs/screenshots/assist-key-tour-6.png" width="200" alt="Assist key tour, page 6"><br>Assist key tour, page 6</td>
  </tr>
</table>

</details>

## Features

### Glyph interface

| Feature | What it does |
| --- | --- |
| Lighting | Master switch, 8 brightness levels, Battery Saver support and a Glyph Torch |
| Flip to Glyph | Put the phone face down to silence it and let the lights take over. Your ringer mode comes back when you pick it up |
| Calls | Animations for all calls, for single contacts and for supported calling apps |
| Notifications | Animations per app and per notification channel |
| Essential Notifications | Keeps a light on for the notifications that matter to you |
| Charging | Battery level on the lights when you plug in, with a choice of strip and direction |
| Shake to show battery level | Shake the phone while it charges to see the level again |
| Progress, volume and music | Media progress, a volume indicator and a music visualizer |
| Auto Generator | Creates animations from your own audio, on the phone, with CSV export |
| Ringtone sync | Plays the Glyph animation stored in compatible Ogg ringtones |
| Quiet hours | Turns the lights off on a schedule |
| Quick Settings | Tiles for Glyph controls |

All 36 light channels have an on-screen preview. A short tour introduces the main features.

### Assist key

Choose a separate action for a single, double and long press. A short tour shows how it works.

- **Open:** any app, camera, wallet or the digital assistant
- **Lights:** flashlight or Glyph Torch
- **Media:** play or pause, next and previous
- **Sound:** normal, vibrate, silent, or cycle through them
- **System:** screenshot, home, back, recent apps and notification shade

From the lock screen, apps and the wallet open only after you unlock the phone. The camera opens in Android's secure camera mode. Pocket detection, haptic feedback and use with the screen off are optional. See [how each action works](docs/rom-integration.md#assist-key-input-and-action-support).

### Camera

GlyphEngine can also show the Nothing Camera's fill light and its 3 and 10 second timer countdowns. This part is optional and needs the camera from a matching ROM. See [Nothing Camera](rom/README.md#nothing-camera).

## Status

AsteroidsParts and GlyphEngine run in a LineageOS 24.0 `user` build on the Phone (3a).

| Area | Status |
| --- | --- |
| Settings pages, tours and previews | Working on the phone |
| GlyphEngine and physical lights | Working on the phone |
| Flip to Glyph | Working on the phone |
| Charging and shake to show battery level | Working on the phone |
| Assist key | Working on the phone |
| Camera light and countdown | Working on the phone |
| Cellular calls, contacts and ringtones | Tested in development builds with one SIM |
| Dual SIM calls and calling apps | Implemented, needs more testing |
| App and channel notifications, Essential Notifications | Implemented, needs more testing |
| Progress, volume and music visualizer | Implemented, needs more testing |

## Add it to a ROM

1. Check out this repository at `packages/apps/AsteroidsParts`.
2. In `device.mk`, before the device's own overlays:

   ```make
   ASTEROIDSPARTS_GLYPH := true
   $(call inherit-product, packages/apps/AsteroidsParts/rom/asteroidsparts.mk)
   ```

3. In `BoardConfig.mk`, after the device's `TARGET_FS_CONFIG_GEN` and SELinux directories:

   ```make
   include packages/apps/AsteroidsParts/rom/BoardConfig.mk
   ```

`ASTEROIDSPARTS_GLYPH` needs the AW20036 lease driver in the kernel, and a device tree that gives GlyphEngine sole use of the lights. The [integration guide](docs/integration-guide.md) has every change step by step: kernel, device tree, SELinux, signing and how to check the result.

## Architecture

```mermaid
flowchart TD
    UI[Settings pages in Jetpack Compose] --> Settings[Settings stored with DataStore]
    UI --> Controller[Glyph controller]
    Settings --> Controller
    Monitors[Charging, calls, notifications and other monitors] --> Controller
    Controller --> Playback[Playback priority and animation engine]
    Playback -- Private AIDL --> Engine[GlyphEngine]
    Camera[Nothing Camera] -. Optional .-> Engine
    Engine --> Lease[Kernel lease, one owner at a time]
    Lease --> Driver[AW20036 LED driver]
    Key[Assist key] --> Handler[Key handler in system_server]
    Handler -- Private AIDL --> Assist[Assist key service]
    Assist --> Actions[App and system actions]
```

- **AsteroidsParts** has the settings and decides which animation plays.
- **GlyphEngine** is a separate app and the only one that writes to the lights. It accepts AsteroidsParts and, for its own light, the ROM's Nothing Camera.
- **The kernel lease** allows one owner at a time and resets the lights when that owner closes it.
- **The key handler** takes the physical key before it reaches other apps. With Assist key turned off, a press does nothing.

## Tech stack

- Kotlin and Kotlin coroutines
- Jetpack Compose / Material 3
- Android dynamic color (Monet)
- Preferences DataStore / StateFlow
- Android Telephony, sensor and notification APIs
- Private AIDL between the ROM client and GlyphEngine
- Gradle and Android Gradle Plugin
- JUnit and Android instrumentation tests

## Build the apps

You need Android Studio or a compatible JDK, and Android SDK 37.2. The Gradle wrapper pins the build tools.

| Command | Result |
| --- | --- |
| `./gradlew :app:assembleDebug` | Development app with a dashboard. Lights are on-screen only |
| `./gradlew :app:assembleRelease` | Standalone app with on-screen previews |
| `./gradlew :app:assembleRom :glyphengine:assembleRelease` | Unsigned pair for a ROM |
| `rom/sign-apks.sh <keystore> <alias>` | Builds and signs the ROM pair |

Keep your keystore outside this repository.

### Tests

```bash
# JVM unit tests
./gradlew :app:testDebugUnitTest

# Compile instrumentation without altering a configured device
./gradlew :app:compileDebugAndroidTestKotlin
```

For runtime diagnostics:

```bash
adb logcat -v time -s GlyphCalls GlyphVoip GlyphCharging GlyphFlip GlyphNotifications
```

<details>
<summary>Test the lights on an older ROM, without GlyphEngine</summary>

Use a Nothing Phone (3a) running an Android 17 ROM with the compatible `com.nothing.thirdparty` GlyphAdapter and `co.aospa.glyph` ParanoidGlyph services installed. Root is not required for the temporary Binder transport.

Build the explicit legacy variant for this test. Both debug variants use the same output path. Update an existing development installation only with a compatible signer.

```bash
./gradlew :app:assembleDebug -PlegacyGlyphBridge=true
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

1. Keep the ROM's Glyph master switch enabled, but disable its corresponding feature animations and Essential Notifications to avoid conflicting LED output.
2. Enable the feature you want to test in AsteroidsParts.
3. Open the debug diagnostics activity:

   ```bash
   adb shell am start -n dev.sam.asteroidsparts/.debug.GlyphDiagnosticsActivity
   ```

4. Start the relevant charging, Flip to Glyph or call monitor. Grant the requested permissions for that feature. For VoIP and ordinary notifications, grant notification listener access instead.
5. Stop the test monitors normally when finished. In particular, verify your ringer mode has been restored after Flip to Glyph testing.

The debug monitors are opt-in and do not automatically start at boot. Release builds currently use visual-only preview output and do not include the development services.

</details>

## Project structure

```text
app/src/
├── main/
│   ├── java/dev/sam/asteroidsparts/
│   │   ├── features/
│   │   │   ├── actions/       # Typed actions, Android adapters and launcher catalog
│   │   │   ├── assist/        # Assist settings, UI, recognizer and runtime
│   │   │   └── glyph/
│   │   │       ├── controller/    # Runtime policy and playback ownership
│   │   │       ├── data/          # Settings models and persistence
│   │   │       ├── engine/        # Frame generation and animation playback
│   │   │       ├── hardware/      # Device profile and hardware boundary
│   │   │       ├── calls/         # Cellular and VoIP call handling
│   │   │       ├── charging/      # Charging and progress
│   │   │       ├── gestures/      # Flip to Glyph
│   │   │       ├── notifications/ # Notification rules and playback
│   │   │       └── ...            # Additional feature screens
│   │   └── ui/               # Shared components and theming
│   └── assets/glyph/          # Bundled animation assets
├── debug/                    # Development transport and diagnostics
├── monitors/                 # Shared debug and ROM event monitors
├── rom/                      # ROM services, GlyphEngine client and private AIDL
├── release/                  # Release-specific transport
├── test/                     # JVM unit tests
└── androidTest/              # Instrumentation tests

glyphengine/                  # Independent hardware backend and bound service
rom/                          # Product makefiles, key handler, SELinux rules and signed APKs
docs/                         # Technical design and testing notes
```

For implementation details, see the [hardware boundary](docs/glyph-hardware.md), [playback engine](docs/glyph-playback.md), [runtime controller](docs/glyph-controller.md), [settings repository](docs/glyph-settings.md), [embedded ringtone support](docs/glyph-ringtone.md), [notification channels](docs/glyph-notification-channels.md) and [GlyphEngine](docs/glyph-phase11.md).

## Roadmap

- [x] Both pages in Settings
- [x] GlyphEngine and the Assist key handler in the device tree
- [x] A `user` build running on the phone
- [ ] Finish testing notifications, calling apps, music and dual SIM
- [ ] Longer checks of suspend, heat and recovery after a service stops

## Privacy

Settings stay on the phone. Contact rules store Android's contact lookup keys, not phone numbers or names. Essential Notifications compares your keywords with notification text in memory. The keywords and the names of notification channels are stored on the phone, and a channel name can include the name of a chat.

Notification access lets an app see all your notifications, so turn it on only if you want the notification features. Contacts, phone, call log, microphone and Do Not Disturb access are used only by the features that need them. The microphone permission is for the music visualizer.

## Credits

Developed by **Sameer Saifi**.

- [Android Open Source Project](https://source.android.com/) and [LineageOS](https://lineageos.org/) for the platform.
- [Paranoid Glyph](https://github.com/AOSPA/android_packages_apps_ParanoidGlyph) by **Paranoid Android**. It was the reference for how the Glyph hardware works.
- [hiroshi](https://github.com/NullDebris/packages_apps_ParanoidGlyph) for bringing Paranoid Glyph to the Phone (3a). The Glyph animations, phone drawing and light shapes used here come from that work.
- [Lucide](lucide.LICENSE) and [Material Symbols](material-symbols.LICENSE) for icons.
- Nothing for the Glyph Interface and the phone.

AsteroidsParts is an independent project. It is not an official Nothing or LineageOS app.

## License

Copyright 2026 Sameer Saifi

AsteroidsParts is available under the [Apache License 2.0](LICENSE). Files from other projects keep their own copyright and terms. The bundled Glyph animations, phone drawing and light shapes are not covered by this license. See [NOTICE](NOTICE).
