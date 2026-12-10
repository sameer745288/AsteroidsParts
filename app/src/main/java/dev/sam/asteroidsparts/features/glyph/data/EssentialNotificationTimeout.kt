package dev.sam.asteroidsparts.features.glyph.data

/** Finite by default. Unlimited is an explicit opt-in. */
internal enum class EssentialNotificationTimeout(val label: String, val durationMillis: Long?) {
    SECONDS_30("30 seconds", 30_000L),
    MINUTE_1("1 minute", 60_000L),
    MINUTES_5("5 minutes", 300_000L),
    MINUTES_10("10 minutes", 600_000L),
    MINUTES_30("30 minutes", 1_800_000L),
    HOUR_1("1 hour", 3_600_000L),
    UNLIMITED("Until dismissed", null);

    companion object {
        val DEFAULT = MINUTES_10
        fun restore(value: String?): EssentialNotificationTimeout =
            entries.firstOrNull { it.name == value } ?: DEFAULT
    }
}
