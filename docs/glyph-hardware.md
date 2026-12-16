# Phone (3a) Glyph hardware boundary

The gated ROM client uses authenticated private AIDL to reach
[GlyphEngine](glyph-phase11.md). Its `GlyphEngineService` uses `GlyphSessionOwner`
to hold the exclusive kernel lease while `Phone3aGlyphHardware` delivers frames.
The default debug and standalone release transports are visual-only. The opt-in
legacy development bridge is separate from this hardware path.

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
- `frame_brightness` receives 36 space-separated integers in logical order.
  The driver applies the physical permutation. Upper-left uses 0–19, right
  uses 20–30 and lower-left uses 31–35.
- 12-bit source intensity 0..4095 scales by integer division to 0..selected
  brightness, where levels 1..8 correspond to 31, 62, 93, 124, 155, 186, 217, 255.
- GlyphEngine uses full frames. It does not use the reference driver's
  `all_white_brightness` or `single_brightness` interfaces.
- Clear means a full zero frame, without notification overlays. Essential
  Notifications, scheduling, priority and master state belong above this layer.

GlyphEngine requires `/dev/aw20036_lease` before any native write. Keep the
client and service disabled until the kernel lease, final-close reset, DAC,
SELinux and actual frame delivery have been validated with exclusive ownership.
A failed write leaves the physical state uncertain.
