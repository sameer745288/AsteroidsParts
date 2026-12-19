# Embedded ringtone animations (Phase 6D.3)

The reference ParanoidGlyph OGGParser/ToneHelperService establish the Nothing
metadata contract: `AUTHOR` is Base64-encoded zlib-compressed CSV. AsteroidsParts
implements its own bounded Ogg packet and comment reader for Vorbis and Opus,
then validates the CSV using the existing 36-channel, 60 FPS animation parser.
It rejects ambiguous/malformed metadata and oversized input. No audio decoder,
CRC verifier, or arbitrary audio-to-Glyph generator is included.

Selection order: explicit contact Glyph rule, compatible embedded ringtone if
Sync with ringtone is enabled, then the saved global fallback. Contact custom
ringtone URIs are consulted when a caller has been resolved. Otherwise the public
RingtoneManager default URI is used. The debug implementation restricts this
best-effort ringtone selection to one confirmed active SIM. Inaccessible media,
unsupported files and silent defaults fall back without changing sound settings.
No extra permissions are introduced. No phone numbers, contact keys or media URIs
are logged or saved by the new reader.

The engine starts on the ringing event (after identity and metadata resolution),
not the actual Telecom audio clock; delays, looping gaps, ringtone overrides and
silent/DND policies can differ from sound playback. Exact synchronization and
per-phone-account ringtone resolution require further ROM integration. Existing
The preview card continues to preview the selected fallback without sound. No
additional audio is played by AsteroidsParts. Embedded data is read once per
playback configuration; max 60 seconds of animation at 60 FPS.

Test with a compatible Ogg ringtone, then an ordinary ringtone; check `adb logcat
-s GlyphCalls` for `Playing embedded ringtone animation` versus `Playing
configured call animation`. Toggle synchronization off, test an explicit contact
rule, answer and reject calls, and verify that normal previews work afterwards.
