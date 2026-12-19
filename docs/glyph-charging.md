# Charger-triggered Glyph playback (Phase 6A)

The permanent charging monitor observes Android's sticky `ACTION_BATTERY_CHANGED` broadcast. Initial state is a baseline, not a charging event. An unplugged-to-plugged transition generates a three-second animation (two-second fill to the actual battery fraction, one-second hold). Repeated battery updates do not replay it. Invalid battery readings are skipped. Disconnecting cancels active playback. Changing charging enable/strip/direction cancels the pulse; the shared controller also enforces master switch, brightness and power-save policy. If another owner holds the output lock, the event is dropped instead of queued. The engine handles LED cleanup. A bounded partial wake lock helps short playback with screen off.

## Shake to show battery level

While external power is connected, a deliberate back-and-forth shake replays the same fill at the current battery level. The detector needs four alternating strokes over 10 m/s² within 1.5 seconds, so bumps, lifting and turning the phone over are ignored. The Phone (3a) has no wake-up accelerometer, so the monitor holds a partial wake lock while it listens. Both stop on disconnect, when the option is off and whenever the runtime policy blocks Glyph output.

## Debug host

The normal APK cannot depend on manifest charger broadcasts or assume it can start a service from the background. A debug-only, non-exported `specialUse` foreground service is explicitly started from Glyph Diagnostics while visible. It hosts the permanent monitor using the existing debug Binder transport. A notification allows stopping it; the diagnostics screen also has a stop button. It does not auto-start at boot, restart after process death, or survive force-stop. Release builds have no service or debug permissions; the final ROM host must supply native transport, appropriate wake-lock and SELinux permissions, and a lifecycle independent of UI. Clover still limits brightness and must have its master switch enabled while its own charging/other competing features are disabled for isolation.

## Device test

Enable Battery level in AsteroidsParts Charging and select a strip/direction. Disable Clover's charging indicator and Essential Notifications. Open debug diagnostics, start charging monitor, allow notifications if desired, go home, unplug and reconnect. Verify the fill reaches actual battery percentage (not 100%), other strips stay off, and LEDs clear after the pulse. Repeat with screen locked, change direction, disable charging/master switch, unplug midway, and stop monitor. Battery Saver is typically switched off by Android on charger connection; it is evaluated by the shared controller rather than forcing system power policy. Test policy in previews separately. Raw diagnostic pulses deliberately bypass policy but share the output lock.

`adb logcat -s GlyphCharging` shows playback results or transport failures. Stop the monitor before updating/uninstalling the app. This test does not validate direct sysfs or production ROM integration.

### Percentage display resolution

Charging and progress indicators use the nearest whole LED count at uniform
intensity, rather than lighting an extra fractional-brightness channel. The
20-, 11- and 5-channel strips have nominal steps of 5%, 9.09% and 20%,
respectively. The preview reports represented fill, not the actual battery
percentage; its demonstration runs from empty to full. Automatic charging uses
the measured system percentage and logs both that target and the lit channel
count. Volume and CSV animations retain fractional brightness.
