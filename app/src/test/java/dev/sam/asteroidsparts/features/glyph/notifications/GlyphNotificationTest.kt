package dev.sam.asteroidsparts.features.glyph.notifications

import org.junit.Test

class GlyphNotificationTest {
    @Test fun filtering() = GlyphNotificationChecks.filtering()
    @Test fun rules() = GlyphNotificationChecks.rules()
    @Test fun channelRules() = GlyphNotificationChecks.channelRules()
    @Test fun channelDiscovery() = GlyphNotificationChecks.channelDiscovery()
    @Test fun deduplication() = GlyphNotificationChecks.deduplication()
    @Test fun routes() = GlyphNotificationChecks.routes()
}
