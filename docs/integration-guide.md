# Integration guide

How to add AsteroidsParts, GlyphEngine and the Assist key handler to a ROM for the Nothing Phone (3a). Every step comes from the LineageOS 24.0 build that runs on the A059.

Do the steps in order. Start with the kernel: GlyphEngine does nothing without it.

## What you need

| Dependency | Needed for | Notes |
| --- | --- | --- |
| Nothing Phone (3a), model A059, or Phone (3a) Pro, model A059P, device `asteroids` | Glyph | The apps check both values and refuse other models. The Pro needs version 1.0.1 and is not tested yet |
| LineageOS 24.0, Android 17 (API 37) | Everything | The key handler uses LineageOS's device key handler hook. Another base needs the same hook |
| Kernel with the Awinic AW20036 driver in `drivers/leds/aw20036` | Glyph | Tested with the 6.1 kernel for `sm7635` |
| The two kernel commits from step 1 | Glyph | They add the exclusive lease |
| Your device tree | Everything | Steps 2 to 5 |
| A signing key of your own | Your own app builds | The included APKs are already signed as a pair |
| Android SDK 37.2 and a compatible JDK | Your own app builds | Gradle downloads the rest |
| Nothing Camera with the Glyph patch | Camera light | Optional, see step 7 |

You do not need Nothing's Glyph apps, ParanoidGlyph, GlyphAdapter or a Glyph lights HAL. They have to go, see step 2. No patch to `frameworks/base` is needed.

For the **Assist key only**, skip steps 1, 2 and 5, and leave `ASTEROIDSPARTS_GLYPH` at `false`. The Glyph interface page still shows in Settings, but it cannot turn on the lights.

## How the parts fit together

```text
AsteroidsParts ── private AIDL ──► GlyphEngine ── /dev/aw20036_lease ──► AW20036 driver
      ▲                                 └──────── operating_mode, frame_brightness ───┘
      │ private AIDL
Key handler in system_server ◄── gpio-keys, scan code 250
```

Only GlyphEngine may open the lease and write to the lights. File permissions, SELinux and the driver each enforce that. Glyph runs for the phone's main user, after the first unlock.

## Step 1: Kernel

### 1.1 Add the lease

Take these two commits from the [kernel repository](https://github.com/sameer745288/android_kernel_nothing_sm7635/tree/seventeen), in this order:

| Commit | Change |
| --- | --- |
| [`d6e5f3392826`](https://github.com/sameer745288/android_kernel_nothing_sm7635/commit/d6e5f33928267d3ccf228374506a87ee37c2f5e6) | `leds: aw20036: Add an exclusive lease mode` |
| [`69110da24443`](https://github.com/sameer745288/android_kernel_nothing_sm7635/commit/69110da244439c3209a74c27cf8b503ca8b2f817) | `ARM64: configs: pineapple_GKI: Enable the exclusive AW20036 lease` |

```bash
cd kernel/nothing/sm7635
git fetch https://github.com/sameer745288/android_kernel_nothing_sm7635 seventeen
git cherry-pick d6e5f33928267d3ccf228374506a87ee37c2f5e6 69110da244439c3209a74c27cf8b503ca8b2f817
```

The first commit changes `drivers/leds/aw20036/` and adds `CONFIG_LEDS_AW20036_EXCLUSIVE`, which is off by default. The second one turns it on.

### 1.2 Check the config

`arch/arm64/configs/vendor/pineapple_GKI.config` has to contain:

```text
CONFIG_LEDS_AW20036=m
CONFIG_LEDS_AW20036_EXCLUSIVE=y
```

### 1.3 What the driver does in this mode

| Interface | Behavior |
| --- | --- |
| `/dev/aw20036_lease` | One holder at a time. A second open returns `EBUSY` |
| `operating_mode` | Accepts exactly `1`, from the holder only. Programs the controller |
| `frame_brightness` | Accepts exactly 36 numbers from 0 to 255, separated by single spaces, from the holder only |
| Closing the lease, or the holder dying | Resets the controller and turns the lights off |
| A failed I2C transfer | Ends the lease and turns the lights off |
| Suspend and resume | Suspend ends the lease. After resume the lights stay off, and the driver sends the uevent `ASTEROIDS_GLYPH_RESET=1` |

The old interfaces are gone in this mode: `/dev/led_strips`, `all_white_brightness`, `single_brightness`, effects and the debug attributes. Anything that still uses them stops working.

### 1.4 Check the devicetree and the module

These are in the stock-based trees already. Check that yours has them.

The LED controller, in `asteroids-common.dtsi`:

```dts
aw20036_led@3a {
	compatible = "awinic,aw20036_led";
	reg = <0x3a>;
	irq-gpio = <&tlmm 52 0>;
	reset-gpio = <&tlmm 54 0>;
	aw20036,led {
		aw20036,name = "aw20036_led";
		aw20036,imax = <1>;
		aw20036,brightness = <128>;
		aw20036,max_brightness = <255>;
	};
};
```

The key, in `asteroids-common-pmic.dtsi`. `KEY_AI` is Linux key code 250:

```dts
ai_key {
	label = "ai_key";
	gpios = <&tlmm 71 GPIO_ACTIVE_LOW>;
	linux,input-type = <1>;
	linux,code = <KEY_AI>;
	gpio-key,wakeup;
	debounce-interval = <15>;
	linux,can-disable;
};
```

`led_aw20036.ko` has to be in the device's module load list, such as `modules.load.vendor_dlkm`.

## Step 2: Remove the old Glyph owners

Nothing else may write to the lights. In `device.mk`, remove:

```make
PRODUCT_PACKAGES += \
    ParanoidGlyph

$(call soong_config_set,nothing_glyph,device,phone3a)

PRODUCT_PACKAGES += \
    android.hardware.lights-service.glyph
```

Remove `GlyphAdapter` too, if your tree installs it. Then remove what belonged to them:

| File | Remove |
| --- | --- |
| `init/init.asteroids.rc` | Every `chown` and `chmod` line for `aw20036_led` |
| `init/ueventd.asteroids.rc` | The `/dev/led_strips` line |
| `sepolicy/vendor/device.te` | `type led_device, dev_type;` |
| `sepolicy/vendor/file_contexts` | The `/dev/led_strips` label |
| `sepolicy/vendor/hal_light_default.te` | `allow hal_light_default led_device:chr_file rw_file_perms;` |
| `hardware/nothing`, if you use it | Its Glyph SELinux rules, such as `sepolicy/glyph`, and the part of `config.mk` that loads them |

The Glyph lights HAL serves only the Glyph lights. The screen backlight and the flashlight do not use it. Without it, Android logs one error about a missing lights HAL and carries on.

## Step 3: Add the repository

In `.repo/local_manifests/`, with your own remote:

```xml
<project path="packages/apps/AsteroidsParts" name="AsteroidsParts" remote="asteroids" revision="refs/heads/main" />
```

The path has to be `packages/apps/AsteroidsParts`, because the makefiles and SELinux files use it.

## Step 4: Device tree

### 4.1 `device.mk`

Put this **before** the device's own `DEVICE_PACKAGE_OVERLAYS`. The first overlay wins, and the Assist key needs its values to win.

```make
# Glyph needs the AW20036 lease kernel (CONFIG_LEDS_AW20036_EXCLUSIVE).
ASTEROIDSPARTS_GLYPH := true
$(call inherit-product, packages/apps/AsteroidsParts/rom/asteroidsparts.mk)
```

### 4.2 `BoardConfig.mk`

Put this **after** the device sets `TARGET_FS_CONFIG_GEN` and its SELinux directories:

```make
include packages/apps/AsteroidsParts/rom/BoardConfig.mk
```

### 4.3 Assist key mapping

In `gpio-keys.kl`, which the device installs to `/vendor/usr/keylayout/`:

```text
key 250   ASSIST
```

### 4.4 Device and model

```make
PRODUCT_DEVICE := asteroids
PRODUCT_MODEL := A059
```

GlyphEngine and the app compare the device name without case, so `Asteroids` works too. A ROM for both phones can set the model to `A059P` on the Pro at boot.

### 4.5 What the module adds for you

| Part | Added by |
| --- | --- |
| `AsteroidsParts` and `GlyphEngine` in `system_ext` | `asteroidsparts.mk` |
| `asteroids-assist-key.jar`, loaded by system_server | `asteroidsparts.mk` |
| Overlay that registers the key handler and turns off Android's own Assist key actions | `rom/overlay` |
| Feature `dev.sam.asteroidsparts.GLYPH_HOST` and the group permission | `asteroids-glyph-host.xml`, with Glyph on |
| Group `vendor_asteroids_glyphengine`, ID 2918 | `rom/config.fs`, with Glyph on |
| SELinux domain, node labels and the rules that keep others out | `rom/sepolicy`, with Glyph on |

Check that your device does not use group ID 2918 already.

The overlay replaces two whole lists: `config_deviceKeyHandlerLibs` and `config_deviceKeyHandlerClasses`. It keeps LineageParts' gesture handler. If your device has another key handler, add it to both lists in the same order.

It also sets `config_deviceHardwareKeys` and `config_deviceHardwareWakeKeys` to `64`, which leaves only the volume keys. The Assist key belongs to AsteroidsParts.

## Step 5: Give GlyphEngine the lights

In `init/ueventd.asteroids.rc`:

```text
# Glyph. Only the GlyphEngine group may hold the lease or write frames.
/dev/aw20036_lease    0440   root   vendor_asteroids_glyphengine
/sys/devices/platform/soc/8c0000.qcom,qupv3_1_geni_se/880000.i2c/i2c-7/7-003a/leds/aw20036_led operating_mode 0220 root vendor_asteroids_glyphengine
/sys/devices/platform/soc/8c0000.qcom,qupv3_1_geni_se/880000.i2c/i2c-7/7-003a/leds/aw20036_led frame_brightness 0220 root vendor_asteroids_glyphengine
```

If your device tree has its own SELinux compatibility files, such as `sepolicy/private/compat/202404/202404.ignore.cil` and `202504/202504.ignore.cil`, add the new type to their `new_objects` list:

```text
(typeattributeset new_objects
  ( new_objects
    asteroids_glyphengine))
```

The I2C bus number is part of the path. If `i2c-7` is different on your kernel, change it in all three places:

1. `init/ueventd.asteroids.rc` in the device tree
2. `rom/sepolicy/vendor/genfs_contexts`
3. `DEVICE_PATH` in `rom/assistkey/src/dev/sam/assistkey/GlyphHost.java`

## Step 6: APKs and signing

`rom/prebuilts` has both signed APKs, and `rom/glyph/asteroids-glyph.x509.pem` has the matching public certificate. They work as they are. The ROM's own platform key does not matter for them.

To build and sign your own pair:

```bash
rom/sign-apks.sh /path/to/your.jks your-alias
```

The script builds both apps, signs them with one key, and updates the APKs and the certificate. These rules matter:

- **Both APKs need the same key.** GlyphEngine refuses a client with another signature.
- **The certificate has to match the APKs.** SELinux uses it to put GlyphEngine in its own domain. With another certificate, GlyphEngine runs as a normal app and cannot reach the lights.
- **Keep your keystore out of every repository**, and back it up.
- **A new key is not an update.** Android does not accept it over an installed copy with the old key. Plan for a data format.

The build imports both APKs with their own signature. AsteroidsParts lists two optional window libraries in `Android.bp`. If a change adds another library to the APK, update that list in the same order, or `user` and `userdebug` builds stop at `verify <uses-library>`.

## Step 7: Nothing Camera (optional)

The stock camera asks the lights HAL for its Glyph fill light and timer countdown. That HAL is gone, so the camera needs a small patch that sends those requests to GlyphEngine's `CameraLightService` instead.

GlyphEngine accepts a camera only if all of these are true:

- its package is `com.nothing.camera`
- it is part of the ROM image
- it has the permission `android.permission.CONTROL_DEVICE_LIGHTS`, which needs the platform key or an entry in the privileged permission list

AsteroidsParts always comes first. The camera light goes off while AsteroidsParts needs the lights and returns afterwards. Everything else works without this step.

## Step 8: Build

Build the ROM as usual. A change to the key handler, the AIDL files, the overlay or SELinux needs a new ROM build. A change to only the apps needs new signed APKs.

## Step 9: Check it on the phone

Some of these need `adb root`, which a `user` build does not have. Check them on a `userdebug` or `eng` build first.

| Check | Command | Expected |
| --- | --- | --- |
| Glyph host is on | `adb shell pm list features \| grep GLYPH_HOST` | `feature:dev.sam.asteroidsparts.GLYPH_HOST` |
| Both apps are installed | `adb shell pm list packages dev.sam` | `dev.sam.asteroidsparts` and `dev.sam.glyphengine` |
| Kernel option, as root | `adb shell "zcat /proc/config.gz \| grep AW20036"` | `CONFIG_LEDS_AW20036_EXCLUSIVE=y` |
| Lease owner, as root | `adb shell ls -lZ /dev/aw20036_lease` | Group `vendor_asteroids_glyphengine`, label `vendor_asteroids_lease` |
| GlyphEngine's domain, as root | `adb shell "ps -AZ \| grep glyphengine"` | `u:r:asteroids_glyphengine:s0` with categories |
| Key code | `adb shell getevent -l`, then press the key | An event with code 250, shown as `KEY_AI` or `00fa` |
| Errors | `adb logcat -s AsteroidsAssistKey AsteroidsGlyphHost` | No errors |

Then check by hand:

1. **Settings** shows Glyph interface and Assist key.
2. The **Glyph Torch** and an animation preview light up the back.
3. **Charging** shows the battery level, and a shake shows it again.
4. **Flip to Glyph** works, and your ringer mode comes back.
5. A **single, double and long press** of the Assist key each run their own action.
6. The lights still work after the phone has slept and after a restart.

## Troubleshooting

| Problem | Likely cause |
| --- | --- |
| Glyph settings open, but no light turns on | The kernel lacks the lease, or GlyphEngine is not in its SELinux domain. Check step 9 |
| `/dev/aw20036_lease` is missing | `CONFIG_LEDS_AW20036_EXCLUSIVE` is off, or `led_aw20036.ko` did not load |
| `permission denied` for GlyphEngine | The path in step 5 does not match, or the certificate does not match the APKs |
| The build stops with `Missing rom/glyph/asteroids-glyph.x509.pem` | Run `rom/sign-apks.sh`, or restore the file |
| The build stops at an SELinux `neverallow` with `vendor_asteroids_lease` or `vendor_sysfs_asteroids_frame` | Another rule still gives someone access to the lights. Finish step 2 |
| The build stops at an SELinux compatibility test that names `asteroids_glyphengine` | Add the type to your device's ignore files, see step 5 |
| The build stops at `verify <uses-library>` | The library list in `Android.bp` does not match the APK, see step 6 |
| The Assist key does nothing | Another overlay won. Move the include in step 4.1 before the device's overlays |
| The Assist key opens the assistant | The key handler is not loaded. Check both lists in step 4.5 |
| The camera light does not work | The camera does not have the patch or the permission from step 7 |

## Turn it off

- **Glyph only:** set `ASTEROIDSPARTS_GLYPH := false`, set `glyph_rom_enabled` in AsteroidsParts to `false`, add `android:enabled="false"` to the application in GlyphEngine's manifest, and sign both APKs again. Remove the lines from step 5.
- **Everything:** remove the lines from steps 4 and 5 and the manifest entry.

A kernel with the lease turned on cannot drive the lights for the old Glyph apps. To go back to them, also set `CONFIG_LEDS_AW20036_EXCLUSIVE` to `n`.

## More detail

- [ROM module](../rom/README.md)
- [GlyphEngine and the session contract](glyph-phase11.md)
- [Assist key actions and limits](rom-integration.md)
- [Glyph hardware](glyph-hardware.md)
