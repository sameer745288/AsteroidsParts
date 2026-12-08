package dev.sam.asteroidsparts.features.glyph.data

internal enum class FlipRingerMode(val label: String) {
    FOLLOW_SYSTEM("Follow system"), RING("Ring"), VIBRATE("Vibrate"), SILENT("Silent");

    companion object {
        fun restore(value: String?) = entries.firstOrNull { it.name == value } ?: FOLLOW_SYSTEM
    }
}
