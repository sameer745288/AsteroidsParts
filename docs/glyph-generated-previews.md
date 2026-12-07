# Generated Glyph previews (Phase 4B)

Charging, progress, volume, synthetic music and explicit main-page awakening replay
use the same foreground-only engine and exclusive preview transport as CSV previews.
Charging's persisted `glyph_indicator_settings/charging_strip` defaults to upper-left.
It should be migrated to the eventual typed settings repository. Existing feature
switches are still prototype state. No background listeners are introduced.

## Corrected physical strip mapping

The original preview mapping (0–10, 11–30, 31–35) split the upper-left physical
strip. Device observations and the reference `AudioGlyphGenerator.java` zone
sizes support 0–19 (upper-left), 20–30 (right), 31–35 (lower-left). Both frame
generation and preview rendering now use `GlyphStrip` as the single mapping.
The precise physical direction within each strip still needs device verification.
Disable Essential Notifications for isolated tests: the adapter can overlay LEDs.

The existing vector geometry and theme are unchanged; playback now renders each
channel along its strip instead of displaying a whole-strip intensity. Rounded
ends and continuous strip outlines remain. The selected strip fills in channel
order, with a fractional boundary LED. Progress and volume currently use the right
strip. Music uses a silent
synthetic waveform and not microphone or media capture. The automatic main-page
entrance stays visual-only; tapping its device preview explicitly starts real replay.
Release builds remain visual-only pending native ROM integration. A physical preview
is still subject to the existing adapter's brightness ceiling and policies.
