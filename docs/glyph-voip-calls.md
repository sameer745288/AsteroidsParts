# Third-party call playback (Phase 6D.4)

The Calls page lists installed launcher applications, suggests known calling apps, and permits selecting other apps explicitly. Rules are keyed by package name and stored in GlyphSettingsRepository. Apps are disabled by default; deleting an override disables the app again. The global Calls toggle must also be enabled.

The debug notification listener is system-bound after the user grants notification access. It observes only the current Android user and forwards notification key, package, CallStyle type, call category, full-screen-intent presence and summary flag. It does not read or persist notification text, caller names or messages. The permission itself gives Android's notification listener broad access; revoke it to stop testing. No active notifications are replayed on connect.

An explicit incoming CallStyle is accepted. Explicit ongoing, screening and unknown call types are rejected. For older apps with no call type, the combination of call category and full-screen intent is a heuristic, not a guaranteed indication of ringing. Notification updates and removal cancel playback. Duplicate posts do not reset a 60-second maximum ringing window. The listener never invokes notification actions. Real compatibility must be tested per app.

The permanent monitor uses the existing playback engine, shared call reservation and runtime policy. The cellular monitor publishes a process-local ringing signal, so VoIP playback yields while a cellular call rings if that monitor is running. Simultaneous app calls select the earliest observed eligible event. There is no audio synchronization. The development host and Binder transport are debug-only; native Telecom and notification lifecycle integration remain future work.

## Test

Enable Glyph and Calls, configure the target app and grant notification access in debug diagnostics. Disable Clover's corresponding call animations but leave its Glyph master enabled. Start the cellular monitor too for priority tests. Place a real incoming app call, answer, reject, or let it ring out. Check ordinary messages and outgoing/ongoing calls do not trigger playback. Inspect `adb logcat -s GlyphVoip GlyphCalls`. Logs contain package and structured call metadata, not notification contents.
