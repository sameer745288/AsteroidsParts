package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.engine.GlyphGeneratedPatterns
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame

/** One shared, immutable indicator regardless of how many notifications match.
 * The right strip is the initial Phone (3a) default; the controller applies brightness and policy.
 */
private val essentialFrame = GlyphGeneratedPatterns.indicatorLevel(GlyphStrip.RIGHT, 1f)

internal fun essentialNotificationFrame(matchingKeys: Set<String>): GlyphFrame? =
    if (matchingKeys.isEmpty()) null else essentialFrame
