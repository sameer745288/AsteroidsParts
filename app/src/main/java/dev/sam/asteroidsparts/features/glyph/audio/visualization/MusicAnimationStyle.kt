package dev.sam.asteroidsparts.features.glyph.audio.visualization

/** Projection independent of mode and durable enum names; absent/invalid storage uses brightness. */
internal enum class MusicAnimationStyle(val label: String, val description: String) {
    BRIGHTNESS_PULSE("Brightness pulse", "Adjust LED brightness with audio intensity."),
    PROGRESS_FILL("Progress fill", "Fill and retract Glyph strips with audio intensity."),
}
