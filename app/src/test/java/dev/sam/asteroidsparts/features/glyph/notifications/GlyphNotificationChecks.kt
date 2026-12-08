package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.AppNotificationRule
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.ChannelNotificationRule
import dev.sam.asteroidsparts.features.glyph.data.NotificationChannelCatalog
import dev.sam.asteroidsparts.features.glyph.data.ObservedNotificationChannel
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
    fun channelRules() {
        val channel = signal.copy(channelId = "messages")
        val app = AppNotificationRule(true, "App", true, mapOf(
            "messages" to ChannelNotificationRule(true, "Channel", false),
            "quiet" to ChannelNotificationRule(enabled = false),
            "inherit" to ChannelNotificationRule()))
        val s = settings.copy(notificationApps = mapOf(signal.packageName to app))
        fun resolve(id: String?, current: GlyphSettings = s) =
            NotificationPlaybackConfig.resolve(channel.copy(channelId = id), current, policy)
        check(resolve("messages") == NotificationPlaybackConfig("Channel", false))
        check(resolve("quiet") == null)
        check(resolve("inherit") == NotificationPlaybackConfig("App", true))
        check(resolve("missing") == NotificationPlaybackConfig("App", true))
        check(resolve(null) == NotificationPlaybackConfig("App", true))
        check(resolve("messages", s.copy(notificationApps = mapOf(signal.packageName to app.copy(enabled = false)))) == null)
        check(resolve("messages", s.copy(notificationEnabled = false)) == null)
        check(resolve("messages", s.copy(enabled = false)) == null)
        val reset = s.copy(notificationApps = mapOf(signal.packageName to app.copy(channels = app.channels - "messages")))
        check(resolve("messages", reset) == NotificationPlaybackConfig("App", true))
        val inherited = s.copy(notificationApps = mapOf(signal.packageName to app.copy(pattern = null)))
        check(resolve("inherit", inherited) == NotificationPlaybackConfig("Sharp", false))
    }
    fun channelDiscovery() {
        val one = ObservedNotificationChannel("a", "same", "Messages")
        val two = ObservedNotificationChannel("b", "same", "Mail")
        val initial = NotificationChannelCatalog.merge(emptyMap(), listOf(one, two))
        check(initial == mapOf("a" to mapOf("same" to "Messages"), "b" to mapOf("same" to "Mail")))
        check(NotificationChannelCatalog.merge(initial, listOf(one, one.copy(label = ""))) == initial)
        check(NotificationChannelCatalog.merge(initial, listOf(one.copy(label = "Renamed")))["a"]?.get("same") == "Renamed")
        check(NotificationChannelCatalog.merge(initial, listOf(one.copy(id = ""), one.copy(id = "x".repeat(1001)))) == initial)
        val capped = NotificationChannelCatalog.merge(emptyMap(), (1..150).map { one.copy(id = "$it") })
        check(capped["a"]?.size == 128)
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
        val channel = GlyphRoute.Root.child("category", "Notifications").child("notification-apps", "1")
            .child("notification-app", "pkg:org.example.messages").child("notification-channels", "1")
            .child("notification-channel", "channel:messages=direct/42").child("notification-editor-pattern", "1")
        check(channel.value("notification-channel") == "channel:messages=direct/42")
        check(GlyphRoute.from(channel.segments) == channel)
        check(GlyphRoute.from(channel.segments.map { if (it.startsWith("notification-channel=")) "notification-channel=channel:" else it }) == null)
        check(route.value("notification-app") == "pkg:org.example.messages")
        check(GlyphRoute.from(route.segments) == route)
        check(GlyphRoute.from(listOf("category=Notifications", "notification-app=pkg:bad/name")) == null)
    }
}
