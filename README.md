# AsteroidsParts

**A native Android device settings experience for the Nothing Phone (3a).**

AsteroidsParts is an independently developed, Kotlin-first application for managing the Glyph Interface and Assist Key on the Nothing Phone (3a), codename `asteroids`. Built for Android 17 and LineageOS, it brings device-specific features into a clean, AOSP-inspired Material 3 interface with dynamic colors, predictive back navigation and interactive hardware previews.

The goal is to build a complete, maintainable replacement for the existing device settings and Glyph backend — not simply a different frontend for an existing implementation.

> [!NOTE]
> **Active development / developer preview.** Default debug and standalone release builds are visual-only. Physical development tests use the opt-in GlyphAdapter and ParanoidGlyph bridge on a compatible ROM. The independent [GlyphEngine backend](docs/glyph-phase11.md) remains disabled pending ROM integration and hardware validation. Stock Nothing OS and other devices are not officially supported.

## Features

### Glyph Interface

- Interactive, per-channel previews for all 36 Glyph LED channels.
- Customizable brightness, master switch and Battery Saver integration.
- Coroutine-based animation playback with a 60 FPS target, cancellation and automatic cleanup.
- Synchronized visual and physical animation previews on compatible development builds.
- Automatic charging indicator with selectable strip and fill direction.
- Flip to Glyph with motion filtering, configurable animation and ringer mode restoration.
- Cellular call animations, contact-specific patterns and incoming-call playback priority.
- Embedded Glyph animation extraction from compatible Ogg Vorbis and Opus ringtones.
- Third-party calling app rules and per-app/per-channel notification animations.
- Persistent configuration using Preferences DataStore and reactive state.

### Assist Key

Assist Key stores independent single, double and long press assignments. The Functions and Apps picker supports exact launcher activity and alias identities. The debug input simulator exercises recognition and supported actions. Physical input uses the ROM-only Assist Key service and requires the matching system handler. [Action support and integration](docs/rom-integration.md)

### Development status

| Feature | Status |
| --- | --- |
| Material 3 UI, dynamic colors and predictive back | Implemented |
| Animation engine and physical previews | Device-tested |
| Core settings, master switch and brightness | Device-tested |
| Automatic charging and configurable fill direction | Device-tested |
| Flip to Glyph | Basic operation device-tested; suspended-device detection limited |
| Cellular calls and contact-specific animations | Device-tested on one active SIM |
| Incoming call priority | Basic preemption device-tested |
| Embedded ringtone animation playback | Device-tested; exact audio-clock synchronization pending |
| Dual-SIM call monitoring | Implemented; physical dual-SIM testing pending |
| Third-party call detection | Implemented; app compatibility testing pending |
| App-specific and channel-specific notifications | Implemented; physical testing pending |
| Essential Notifications | Implemented with persistent ownership and expiry |
| Progress, volume and music visualizer | Live monitors and previews implemented; production qualification pending |
| Glyph scheduling and Quick Settings | Implemented · [Quiet hours and master tile](docs/glyph-phase10.md) |
| Auto Generator | Implemented · [Local audio, limits and CSV export](docs/glyph-phase10.md) |
| Assist Key | Recognition, settings, runtime, action adapters and ROM ingress implemented. Physical input and privileged actions require product integration |
| GlyphEngine | Gated ROM backend implemented. Kernel lease, product integration and physical validation pending |

## Architecture

The UI, configuration, feature monitors, animation engine and hardware transport are separated so that device integration can evolve without rewriting the application.

```mermaid
flowchart TD
    UI[Jetpack Compose UI] --> Settings[DataStore settings repository]
    UI --> Controller[Glyph controller]
    Settings --> Controller
    Monitors[Feature monitors] --> Controller
    Controller --> Playback[Playback coordinator and animation engine]
    Playback --> Hardware[Glyph hardware interface]
    Hardware --> Visual[Default debug and release previews]
    Hardware --> Adapter[Opt-in legacy debug bridge]
    Hardware -. Authenticated private AIDL .-> Backend[GlyphEngine]
    Backend --> Lease[Kernel-backed exclusive hardware lease]
    Lease --> Driver[AW20036 driver]
```

AsteroidsParts owns feature decisions, runtime policy and playback priority. GlyphEngine is a separate ROM application responsible for exclusive hardware sessions, frame delivery and cleanup.

The ROM artifact publishes two native Settings entry points, **Glyph interface** and **Assist key**. Debug and standalone visual builds retain the launcher dashboard. See [ROM integration and acceptance](docs/rom-integration.md) for placement, packaging and the remaining product checks.

## Tech stack

- Kotlin and Kotlin coroutines
- Jetpack Compose / Material 3
- Android dynamic color (Monet)
- Preferences DataStore / StateFlow
- Android Telephony, sensor and notification APIs
- Private AIDL between the ROM client and GlyphEngine
- Gradle and Android Gradle Plugin
- JUnit and Android instrumentation tests

## Build from source

### Requirements

- Android Studio compatible with the project's Gradle and Android Gradle Plugin versions.
- Android SDK 37, minor API level 2 (37.2).
- JDK compatible with the configured Android Gradle Plugin.
- Android 17 (API 37) or later for installation.

Clone this repository using the URL from GitHub's **Code** menu, open the project in Android Studio, and sync Gradle. The included Gradle wrapper pins the build tool version.

From the repository root:

```bash
./gradlew :app:assembleDebug
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

For the gated product APKs, build the ROM client and GlyphEngine together. See [build outputs and deployment requirements](docs/glyph-phase11.md#build-targets).

```bash
./gradlew :app:assembleRom :glyphengine:assembleRelease
```

### Hardware testing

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
├── rom/                      # Gated client and shared IGlyphEngine AIDL
├── release/                  # Release-specific transport
├── test/                     # JVM unit tests
└── androidTest/              # Instrumentation tests

glyphengine/                  # Independent hardware backend and bound service
docs/                         # Technical design and testing notes
```

For implementation details, see the [hardware boundary](docs/glyph-hardware.md), [playback engine](docs/glyph-playback.md), [runtime controller](docs/glyph-controller.md), [settings repository](docs/glyph-settings.md), [embedded ringtone support](docs/glyph-ringtone.md) and [notification channels](docs/glyph-notification-channels.md).

## Roadmap

- [ ] Verify both native Settings entries in the target QPR2 product.
- [ ] Integrate GlyphEngine and the Assist Key policy handler into the new device and vendor trees.
- [ ] Qualify hardware ownership, privileged actions, signed migration and rollback.
- [ ] Complete owner-controlled verification on the target device.

## Privacy and permissions

Settings are stored locally. Contact-specific rules use Android contact lookup keys, and the development call monitor does not save caller phone numbers or names. Essential Notifications can match user-configured keywords against eligible notification text in memory. The app stores the configured keywords and observed channel labels locally. Channel labels can include conversation labels.

Notification access grants broad visibility into notifications at the Android permission level. Contacts, phone state, optional call-log access and notification policy access are used only where needed by their respective features. The temporary call-log mechanism is intended to be replaced by a scoped ROM-integrated identity source. Revoke permissions and stop diagnostic monitors when no longer testing.

## Credits and acknowledgements

Developed by **Sameer Saifi**.

- [Android Open Source Project](https://source.android.com/) and [LineageOS](https://lineageos.org/) for the Android platform and ROM ecosystem.
- [The Clover Project — Nothing hardware tree](https://github.com/TheCloverProject-Asteroids/android_hardware_nothing/tree/17) and Paranoid Android contributors for the reference Glyph implementation, hardware contracts and compatibility work.
- Nothing for the Glyph Interface and device hardware.

AsteroidsParts is an independent project and is not an official Nothing or LineageOS application.

## Licensing

A project-wide license has not yet been declared. Existing third-party code, compatibility interfaces and bundled assets remain subject to their respective original terms. Their provenance, applicable licenses and attribution requirements are being reviewed before public distribution. This README does not grant a new license to any third-party material.
