package dev.sam.asteroidsparts.features.glyph.animations

import dev.sam.asteroidsparts.features.glyph.audio.visualization.MusicAnimationStyle
import dev.sam.asteroidsparts.features.glyph.engine.GeneratedLibrary
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.GlyphPreviewSource
import kotlin.math.roundToInt

/**
 * Readable name for a stored pattern key. The key itself is what settings and files keep using.
 * The short code tells apart clips made with the same mode, and is the same on every screen.
 */
internal fun patternLabel(pattern: String): String {
    if (pattern == GlyphPreviewSource.FORWARD_REVERSE) return "Notification animation, then reversed"
    if (!GeneratedLibrary.isId(pattern)) return pattern
    val parts = pattern.split(' ')
    val mode = GeneratorMode.entries.firstOrNull { it.name == parts[2] }?.title ?: "Saved animation"
    return "$mode ${parts.last().takeLast(4).uppercase()}"
}

internal fun patternSummary(pattern: String, reverse: Boolean): String =
    patternLabel(pattern) + if (reverse) " · Reversed" else ""

/** Style and length of a saved clip, for example "Brightness pulse · 12 s". */
internal fun savedClipDetail(id: String): String {
    if (!GeneratedLibrary.isId(id)) return ""
    val parts = id.split(' ')
    val style = MusicAnimationStyle.entries.firstOrNull { it.name == parts[3] }?.label
    return listOfNotNull(style, clipLength(parts[4].dropLast(1).toInt())).joinToString(" · ")
}

internal fun clipLength(frames: Int): String =
    "${(frames / GlyphAnimation.FPS.toFloat()).roundToInt().coerceAtLeast(1)} s"
