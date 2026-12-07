# Phone (3a) Glyph hardware boundary

The Kotlin implementation is independent of Clover's services. Hardware contract reference:
`TheCloverProject-Asteroids/android_hardware_nothing`, branch `17`, uploaded snapshot,
`packages/ParanoidGlyph/phone3a/res/values/{paths,config,animations}.xml`,
`src/co/aospa/glyph/Utils/FileUtils.java`, and `Manager/AnimationManager.java`.
Reference implementation copyright Paranoid Android, Apache-2.0. The new code is an
independent implementation of the observed protocol, not a port of those classes.

- AW20036 sysfs directory: `/sys/class/leds/aw20036_led`.
- Write `1` to `operating_mode` before first frame; refresh after 1 second as in
  the reference's mode refresh policy. Refresh interval is a software policy,
  not a confirmed hardware timeout.
- `frame_brightness` receives 36 space-separated integers, in driver order.
- 12-bit source intensity 0..4095 scales by integer division to 0..selected
  brightness, where levels 1..8 correspond to 31, 62, 93, 124, 155, 186, 217, 255.
- The reference also has `all_white_brightness` and `single_brightness`.
  They are intentionally not exposed yet: use full frames to avoid partial writes
  competing with the future single-owner animation engine.
- Clear means a full zero frame, without notification overlays. Essential
  Notifications, scheduling, priority and master state belong above this layer.
- No physical strip-to-channel mapping is assumed. Reference group counts and
  call sites are not sufficient to verify individual physical LED positions.

This patch does not instantiate the hardware implementation, change permissions,
write to a phone, or disable existing services. The synchronous I/O must be called
from a dedicated background owner, with cancellation and failure handling at the
engine boundary. Instance locking is not a cross-process ownership mechanism.
A failed write is propagated; it does not imply the hardware is off. ROM migration
must establish exclusive ownership and validate sysfs access, permissions, SELinux,
and real frame behavior before enabling it. No debug APK should attempt live writes
while the existing Glyph services still control the device.
