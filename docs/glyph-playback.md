# Glyph playback foundation

The main source set contains the independent CSV parser and coroutine playback engine. No production UI or service is wired to hardware yet. The debug source set contains a temporary Binder transport, using the existing ROM's GlyphAdapter service. The production `Phone3aGlyphHardware` does not depend on Binder.

## Contracts

- Bundled Phone (3a) CSVs: 36 integers per frame, 0–4095, optional trailing comma, 60 frames per second. Parser rejects malformed frames and caps length at 3600 frames (60 seconds).
- Playback: absolute monotonic timeline, finite repeat, reverse order, and expired-frame skipping. Blocking output runs on an I/O dispatcher. One engine instance serializes playback; a future app-wide owner must ensure no competing engine instances or services. Caller cancels and joins before replacement.
- Every started playback attempts hardware clear even after cancellation or an I/O failure. A remote process dying or a hung Binder call can prevent timely cleanup; this is not a hardware fail-safe.
- Debug adapter: relative pattern intensity, not absolute hardware brightness. Existing ROM brightness and Essential Notification overlay still apply. Use Glyph enabled, Essential Notifications disabled and avoid incoming calls or other competing LED effects. No audio or settings writes.
- Diagnostic previews are limited to 30 seconds because the existing ROM service uses a timed wake lock. The activity cancels playback when stopped and keeps its binding until cleanup completes.

## Test

Run `./gradlew :app:testDebugUnitTest :app:installDebug`, then `adb shell am start -n dev.sam.asteroidsparts/.debug.GlyphDiagnosticsActivity`. Select an animation, play it, test Stop and backgrounding, then reverse and repeat. Compare physical patterns with existing ROM previews. Debug-only tests do not prove direct sysfs access or exact physical timing. The Compose picker remains unchanged for this phase.
