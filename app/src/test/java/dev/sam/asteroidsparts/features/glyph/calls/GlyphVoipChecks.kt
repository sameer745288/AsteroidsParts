package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.controller.GlyphRuntimePolicy
import dev.sam.asteroidsparts.features.glyph.data.AppCallRule
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.navigation.GlyphRoute

internal object GlyphVoipChecks {
    fun classify() {
        check(VoipCallSignal.incoming(1, true, false, false))
        check(!VoipCallSignal.incoming(2, true, true, false))
        check(!VoipCallSignal.incoming(3, true, true, false))
        check(!VoipCallSignal.incoming(0, true, true, false))
        check(VoipCallSignal.incoming(null, true, true, false))
        check(!VoipCallSignal.incoming(null, true, false, false))
        check(!VoipCallSignal.incoming(null, false, true, false))
        check(!VoipCallSignal.incoming(1, true, true, true))
    }
    fun lifecycle() {
        val first = VoipCallState().post("a", "com.whatsapp", true, 100)
        check(first.post("a", "com.whatsapp", true, 900) == first)
        check(first.post("a", "com.whatsapp", false, 900).events.isEmpty())
        check(first.remove("a").events.isEmpty())
    }
    fun policyAndRules() {
        val events = VoipCallState().post("a", "com.whatsapp", true, 100).post("b", "org.telegram.messenger", true, 200)
        val settings = GlyphSettings(callEnabled = true, appCalls = mapOf("com.whatsapp" to AppCallRule(true, "Anna", true)))
        val allowed = GlyphRuntimePolicy.Allowed(4)
        fun resolve(s: GlyphSettings?, p: GlyphRuntimePolicy = allowed, ringing: Boolean = false, now: Long = 300L) =
            VoipPlaybackConfig.resolve(events, s, p, ringing, now)
        check(resolve(settings)?.let { it.pattern == "Anna" && it.reverse && it.brightness == 4 } == true)
        check(resolve(settings.copy(appCalls = emptyMap())) == null)
        check(resolve(settings.copy(callEnabled = false)) == null)
        check(resolve(settings.copy(enabled = false)) == null)
        check(resolve(settings, ringing = true) == null)
        check(resolve(settings, GlyphRuntimePolicy.Blocked.POWER_SAVE) == null)
        check(resolve(settings, now = 60_100L) == null)
        check(resolve(null) == null)
    }
    fun stableRoute() {
        val route = GlyphRoute.Root.child("category", "Calls").child("call-app", "pkg:com.whatsapp").child("call-app-pattern", "1")
        check(route.value("call-app") == "pkg:com.whatsapp")
        check(GlyphRoute.from(listOf("category=Calls", "call-app=pkg:bad/name")) == null)
    }
}
