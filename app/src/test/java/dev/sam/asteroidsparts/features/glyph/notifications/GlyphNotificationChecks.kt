package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.AppNotificationRule
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.navigation.GlyphRoute

internal object GlyphNotificationChecks {
    private val signal = NotificationSignal("org.example.messages", false, false, false, true, true)
    private val settings = GlyphSettings(notificationEnabled = true,
        notificationApps = mapOf(signal.packageName to AppNotificationRule(enabled = true)))
    private val policy = GlyphRuntimePolicy.Allowed(3)

    fun filtering() {
        check(signal.eligible)
        for (blocked in listOf(signal.copy(call = true), signal.copy(ongoing = true),
            signal.copy(summary = true), signal.copy(alerting = false), signal.copy(interruptionAllowed = false))) {
            check(NotificationPlaybackConfig.resolve(blocked, settings, policy) == null)
        }
    }
    fun rules() {
        fun resolve(s: GlyphSettings?, p: GlyphRuntimePolicy = policy) = NotificationPlaybackConfig.resolve(signal, s, p)
        check(resolve(settings) == NotificationPlaybackConfig("Sharp", false))
        check(resolve(settings.copy(notificationPattern = "Other", notificationReversed = true)) == NotificationPlaybackConfig("Other", true))
        check(resolve(settings.copy(notificationApps = mapOf(signal.packageName to AppNotificationRule(true, "Custom", true)))) == NotificationPlaybackConfig("Custom", true))
        check(resolve(null) == null)
        check(resolve(settings.copy(enabled = false)) == null)
        check(resolve(settings.copy(notificationEnabled = false)) == null)
        check(resolve(settings.copy(notificationApps = emptyMap())) == null)
        check(resolve(settings.copy(notificationApps = mapOf(signal.packageName to AppNotificationRule(false, "Custom")))) == null)
        for (blocked in GlyphRuntimePolicy.Blocked.entries) check(resolve(settings, blocked) == null)
    }
    fun deduplication() {
        val keys = NotificationDeduplicator(2)
        keys.seed(listOf("old"))
        check(!keys.firstPost("old"))
        check(keys.firstPost("new"))
        check(!keys.firstPost("new"))
        check(!keys.firstPost("over-capacity"))
        keys.remove("new")
        check(keys.firstPost("new"))
        keys.clear()
        check(keys.firstPost("old"))
    }
    fun routes() {
        val route = GlyphRoute.Root.child("category", "Notifications").child("notification-app", "pkg:org.example.messages")
            .child("notification-editor", "-2").child("notification-editor-pattern", "1")
        check(route.value("notification-app") == "pkg:org.example.messages")
        check(GlyphRoute.from(route.segments) == route)
        check(GlyphRoute.from(listOf("category=Notifications", "notification-app=pkg:bad/name")) == null)
    }
}
