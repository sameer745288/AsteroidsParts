package dev.sam.asteroidsparts.features.glyph.notifications

import org.junit.Test

class GlyphNotificationTest {
    @Test fun filtering() = GlyphNotificationChecks.filtering()
    @Test fun rules() = GlyphNotificationChecks.rules()
    @Test fun deduplication() = GlyphNotificationChecks.deduplication()
    @Test fun routes() = GlyphNotificationChecks.routes()
}
