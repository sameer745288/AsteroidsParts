package dev.sam.asteroidsparts.features.glyph.engine

/** Shared logical pattern resolver for settings cards and pickers. */
internal data class GlyphPreviewSource(val path: String, val forwardReverse: Boolean = false) {
    companion object {
        private const val FORWARD_REVERSE = "Use notification animation (forwards-reverse)"

        fun resolve(category: String, pattern: String, notificationPattern: String = "Sharp"): GlyphPreviewSource {
            fun assetName(name: String): String {
                require(name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name) {
                    "Invalid bundled pattern name"
                }
                return name
            }
            return when (category) {
                "call", "notification" -> GlyphPreviewSource("glyph/$category/${assetName(pattern)}.csv")
                "flip" -> when (pattern) {
                    "Default" -> GlyphPreviewSource("glyph/flip.csv")
                    FORWARD_REVERSE -> GlyphPreviewSource("glyph/notification/${assetName(notificationPattern)}.csv", true)
                    else -> GlyphPreviewSource("glyph/notification/${assetName(pattern)}.csv")
                }
                else -> error("Unknown Glyph preview category: $category")
            }
        }
    }
}
