package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.ContactCallRule

internal object GlyphCallChecks {
    fun perSimState() {
        val idle = SimCallState()
        val first = idle.event(1, true, "test-a")
        val both = first.event(2, true, "test-b").event(1, true)
        check(both.selected() == (1 to IncomingCallerState(true, "test-a")))
        check(both.event(2, false).selected() == first.selected())
        check(both.event(1, false).selected() == (2 to IncomingCallerState(true, "test-b")))
        check(both.retain(setOf(2)).selected() == (2 to IncomingCallerState(true, "test-b")))
        check(both.retain(emptySet()).selected() == null)
        check(first.event(1, false).event(1, true).selected() == (1 to IncomingCallerState(true)))
        check(idle.event(2, true).event(1, true).selected()?.first == 2)
    }

    fun safeSubscriptionResolution() {
        check(resolveBroadcastSubscription(2, setOf(1, 2), false) == 2)
        check(resolveBroadcastSubscription(null, setOf(1, 2), false) == null)
        check(resolveBroadcastSubscription(3, setOf(1), true) == null)
        check(resolveBroadcastSubscription(null, setOf(1), true) == 1)
        check(resolveBroadcastSubscription(null, setOf(1), false) == null)
        check(resolveBroadcastSubscription(null, emptySet(), true) == null)
    }

    fun contactOverrides() {
        val settings = GlyphSettings(callEnabled = true, callPattern = "Dolphin", callReversed = true,
            contactCalls = mapOf("a" to ContactCallRule("Ripple", false), "b" to ContactCallRule("Anna", true)))
        val policy = GlyphRuntimePolicy.evaluate(settings, false)
        check(CallPlaybackConfig.resolve(true, settings, policy, "a") == CallPlaybackConfig("Ripple", false, 3))
        check(CallPlaybackConfig.resolve(true, settings, policy, "b") == CallPlaybackConfig("Anna", true, 3))
        for (key in listOf(null, "unknown")) {
            check(CallPlaybackConfig.resolve(true, settings, policy, key) == CallPlaybackConfig("Dolphin", true, 3, sync = true, contactKey = key))
        }
        check(CallPlaybackConfig.resolve(false, settings, policy, "a") == null)
        check(CallPlaybackConfig.resolve(true, settings.copy(callEnabled = false), policy, "a") == null)
        check(CallPlaybackConfig.resolve(true, settings, GlyphRuntimePolicy.Blocked.POWER_SAVE, "a") == null)
        val removed = settings.copy(contactCalls = settings.contactCalls - "a")
        check(CallPlaybackConfig.resolve(true, removed, policy, "a") == CallPlaybackConfig("Dolphin", true, 3, sync = true, contactKey = "a"))
    }

    fun duplicateCallerEvents() {
        val idle = IncomingCallerState()
        val identified = IncomingCallerState(true, "test-number")
        check(idle.event(true).event(true, "test-number") == identified)
        check(idle.event(true, "test-number").event(true) == identified)
        check(identified.event(true, "") == identified)
        check(identified.event(false) == idle)
        check(identified.event(false).event(true) == IncomingCallerState(true))
    }

    fun stableContactRoute() {
        val route = dev.sam.asteroidsparts.features.glyph.navigation.GlyphRoute.Root
            .child("category", "Calls").child("contacts", "1").child("contact", "key:lookup=test/2")
            .child("contact-pattern", "1")
        check(route.value("contact") == "key:lookup=test/2")
        check(dev.sam.asteroidsparts.features.glyph.navigation.GlyphRoute.from(route.segments) == route)
    }

    fun gating() {
        for (ringing in listOf(false, true)) for (master in listOf(false, true))
            for (calls in listOf(false, true)) for (saving in listOf(false, true))
                for (systemSaving in listOf(false, true)) {
                    val settings = GlyphSettings(enabled = master, callEnabled = calls, batterySaver = saving)
                    val policy = GlyphRuntimePolicy.evaluate(settings, systemSaving)
                    val config = CallPlaybackConfig.resolve(ringing, settings, policy)
                    check((config != null) == (ringing && master && calls && !(saving && systemSaving)))
                }
        check(CallPlaybackConfig.resolve(true, null, GlyphRuntimePolicy.Blocked.SETTINGS_UNAVAILABLE) == null)
    }

    fun savedPatternAndBrightness() {
        val settings = GlyphSettings(callEnabled = true, callPattern = "Ripple", callReversed = true, brightnessLevel = 8)
        val policy = GlyphRuntimePolicy.evaluate(settings, false)
        check(CallPlaybackConfig.resolve(true, settings, policy) == CallPlaybackConfig("Ripple", true, 8, sync = true))
        check(CallPlaybackConfig.resolve(false, settings, policy) == null)
        check(CallPlaybackConfig.resolve(true, settings.copy(callSync = false), policy) ==
            CallPlaybackConfig("Ripple", true, 8, sync = false))
        check(!GlyphSettings().callEnabled)
    }
}
