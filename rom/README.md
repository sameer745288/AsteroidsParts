# AsteroidsParts ROM module

Everything the A059 product needs from this project, for LineageOS `lineage-24.0`. Check out the repository at `packages/apps/AsteroidsParts`. For every change a ROM needs, step by step, see the [integration guide](../docs/integration-guide.md).

| Path | Contents |
| --- | --- |
| `../Android.bp` | Both signed APKs, the system_server library and the Glyph host feature file |
| `asteroidsparts.mk` | Product packages and the Lineage overlay |
| `BoardConfig.mk` | Glyph group ID and SELinux directories |
| `assistkey/` | Assist key handler, its system actions and the Glyph runtime host, loaded by the device key handler hook |
| `sign-apks.sh` | Builds and signs both APKs, then exports the public certificate |

## Include it

In `device.mk`, before the device adds its own `DEVICE_PACKAGE_OVERLAYS`:

```make
$(call inherit-product, packages/apps/AsteroidsParts/rom/asteroidsparts.mk)
```

In `BoardConfig.mk`, after the device sets `TARGET_FS_CONFIG_GEN` and its SELinux directories:

```make
include packages/apps/AsteroidsParts/rom/BoardConfig.mk
```

## Sign the APKs

```bash
rom/sign-apks.sh ~/asteroids-product.jks asteroids
```

R8 shrinks and obfuscates both APKs. To read a crash log of such a build, keep its
`app/build/outputs/mapping/rom/mapping.txt` and
`glyphengine/build/outputs/mapping/release/mapping.txt` outside this repository, and use them with
`retrace` from the Android SDK. Every build replaces these files.

Keep the keystore outside this repository and back it up. A build needs the APKs in `rom/prebuilts`. Run the script again after every app change. A change in `assistkey/` or the Assist Key AIDL files also needs a ROM build, because that code runs in system_server.

## Glyph

`ASTEROIDSPARTS_GLYPH` defaults to `false`, which leaves the LED nodes, SELinux policy and Glyph host out of the product. Before setting it to `true` in `device.mk`, the product needs:

1. The AW20036 lease driver, which provides `/dev/aw20036_lease` and resets the LEDs when the lease closes.
2. The device cleanup that gives the LED nodes to the `vendor_asteroids_glyphengine` group and removes the old owners.

The APKs have their own gates: `glyph_rom_enabled` in AsteroidsParts and the application's `enabled` flag in GlyphEngine. Both are on. Change both together, and turn them off for a product without exclusive access and LED shut-off. See [Phase 11](../docs/glyph-phase11.md).

### Nothing Camera

GlyphEngine's `CameraLightService` shows the camera's Glyph fill light and its 3 and 10 second timer countdowns. Only the ROM's own `com.nothing.camera` can use it, through the client in `vendor/nothing/camera/patches`. AsteroidsParts always comes first: the camera light goes off when AsteroidsParts needs the LEDs and returns afterwards. Both APKs of the pair work without the camera part.
