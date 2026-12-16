# Quiet hours, Quick Settings and Auto Generator

## Quiet hours

Open Glyph settings → Schedules. The initial window is 22:00–07:00 daily, disabled.
The weekday mask starts with Monday in bit 0. A selected day includes the start
minute and excludes the end minute. A Monday night carries into Tuesday even if
Tuesday is clear. Equal times or no days disable enforcement until corrected.

The evaluator uses the device zone. A repeated local time uses its first occurrence.
A missing time moves to the first valid instant after the gap. A window collapsed
by the gap is skipped. Touching intervals are merged. The repository stores the
window independently of the master switch.

GlyphController observes the relevant settings and system power, time and zone
changes. It schedules one non-waking RTC listener at the next effective change
and checks for overdue boundaries at admission. A late callback always evaluates
the current clock. The listener uses no exact-alarm access request. Doze, sleep,
cached-process restrictions and process death can delay or discard delivery.
An already lit frame may persist until cleanup runs. Screen wake, settings resume
and controller initialization reconcile state. Reboot retains preferences and
does not start debug monitors. No boot receiver, periodic worker or new wake lock.

Quiet hours block ordinary physical output including calls. Active sessions cancel
and clear before another owner acquires output. On resume the master and Battery
Saver still apply. Current calls and persistent indicators are eligible again,
music needs fresh input, and old volume pulses and temporary animations are dropped.
The explicit raw debug diagnostic still bypasses policy.

## Quick Settings

Add **Glyph lights** manually in the system tile editor. Its active state follows
the saved master switch. A subtitle reports schedule or Battery Saver restrictions.
Loading and unavailable states disable interaction. Long press opens Glyph settings
on hosts supporting tile preferences. The service only observes while listening.

## Auto Generator

Choose a readable system tone or a document. Analysis is local. The app copies at
most 32 MiB into private cache for seekable input and deletes the copy on exit
from the import operation. The first audio track must decode to contiguous mono
or stereo PCM at 8–96 kHz, signed 16-bit or floating point. The limit is 30 seconds
of decoded samples. The Android extractor and installed codecs determine container
and codec support. Raw WAV PCM and compressed tracks such as MP3, AAC/M4A, FLAC
or Ogg are candidates. Device support, protected media and provider access vary.
A provider may block during a read. Cancellation is cooperative between reads,
decoder calls and output rows. Unsaved results survive rotation but die with the
process. No microphone, system capture, upload or broad storage permission is used.

The generator averages stereo samples, uses a Hann-windowed FFT and converts the
waveform and spectrum separately for the existing analysis engine. Its adaptive
gain, onset detection and smoothing feed the music renderer at CSV frame times.
Bass drives channels 0–19, midrange 20–30 and treble 31–35 in band intensity mode.
Pattern rotates these regions on beats. Frequency groups the spectrum into seven
bands. Brightness pulse and progress fill are available for each mode. A partial
last window produces one final frame. Timing follows decoded sample count, including
any padding exposed by the codec. Discontinuous tracks are unsupported.

Press Play to hear the decoded audio and preview synchronized Glyph frames.
Phase 12B retains a private PCM16 WAV of the same contiguous samples analyzed
by the generator (stereo preserved, floating PCM quantized). Its maximum size
is 11,520,044 bytes. The source copy is still deleted after import; the WAV is
removed when the result is replaced or the model is cleared. Orphaned WAVs are
removed at the next generation in a new process. Saved CSVs remain lighting-only.
The MediaPlayer position selects the latest 60 Hz frame, skipping expired frames;
physical IO uses one conflated writer. Audio focus loss, call reservation, screen
exit or playback failure stop the preview. Physical playback uses the existing
controller and stops on policy changes or higher-priority ownership. Visual-only
preview still plays audio. No new permissions or wake locks. Device audio route,
player position accuracy and LED transport latency still require physical testing.
Only the enabled legacy bridge can currently light the phone. The controller
applies global brightness once. CSV export creates a
document with 36 decimal values per row in driver order, 0–4095, no header,
60 rows per second, at most 1,800 rows. Failed export cleanup depends on provider
delete support.

Save or assign to retain a clip. A private library holds up to 64 CSV files with
version, mode, style, frame count and a random suffix in each key. Assignment
sets forward playback and turns sync off for that category. It leaves the feature
switch and specific rules unchanged. Saved clips appear in Custom patterns.
Flip's forward/reverse option mirrors at most the first 15 seconds. Remove a clip
from Auto Generator to reset its assignments. Unreadable generated selections
fall back to Dolphin for calls or Sharp for notifications.

### Phase 12B — Global call and notification sound previews

The global Calls and Notifications preview cards now play the current default
system tone using the same foreground audio clock as Auto Generator. The tone
is copied to a bounded (32 MiB) private, temporary snapshot; embedded Ogg AUTHOR
animation data is read from that same snapshot when sync is enabled. Otherwise
the configured pattern (including retained CSV clips) follows the audio clock.
Reverse affects only the Glyph frames, not sound. Preview playback is limited
to 30 seconds, with LEDs off after the animation ends. Silent or inaccessible
tones retain a light-only preview. Media audio attributes and transient audio
focus are shared with Auto Generator. No tone assignment is changed.

Pattern pickers and per-contact/per-app previews remain light-only. This is
explicit preview playback, not live notification sound interception or exact
Telecom synchronization. Notification runtime still uses configured patterns;
ordinary tones without embedded animation are not automatically beat-matched.
Native integration and measured audio-to-LED latency remain separate work.

### Phase 12B.4: foreground preview isolation

Every explicit card/picker request owns its own ephemeral frame stream and completion
callback. A process-local foreground preview owner cancels superseded requests and
serializes playback through cancellation/transport cleanup, including visual-only
previews. Call reservation or cellular ringing cancels queued/preparing/playing
requests. Pausing/disposal invalidates the attempt so late frames or completion
cannot alter the next preview. No playback state is persisted. The existing
feature settings remain the source of truth; picker drafts are applied only on
Apply. The explicit Flip notification-animation option and notification inheritance
continue to link their configured sources intentionally.

Audio previews temporarily suppress music visualizer output, including when a
visual-only preview remains active across a runtime-policy change. Fresh music
input is required after the preview; other persistent source priorities are
unchanged. Pending charging/progress auto-previews are cleared when leaving the
window, and temporary volume/progress selections return to their normal preview
source. Audio focus cleanup cannot prevent player/writer cleanup. A shared first-use
cache sweep removes abandoned app-owned audio snapshots and new import scratch files,
not unrelated cache contents. The old generic `audio-*.tmp` name is not swept.

Foreground serialization intentionally waits for cleanup rather than admitting two
owners if a provider, legacy transport or hardware operation blocks. Physical
latency, provider blocking, and native driver fault handling remain qualification
items; no native activation gates or ROM integration changes are introduced.
