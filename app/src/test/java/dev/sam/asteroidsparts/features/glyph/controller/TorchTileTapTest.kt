package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.data.GlyphSettings
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class TorchTileTapTest {
    private fun ready() = GlyphSettingsState.Ready(GlyphSettings())

    @Test fun readyTapExecutesImmediately() = runBlocking<Unit> {
        val settings = MutableStateFlow<GlyphSettingsState>(ready())
        var count = 0
        val tap = TorchTileTap(this, settings) { count++ }
        tap.submit()
        assertEquals(1, count)
        tap.submit()
        assertEquals(2, count)
    }

    @Test fun startupTapExecutesOnceAfterReadiness() = runBlocking<Unit> {
        val settings = MutableStateFlow<GlyphSettingsState>(GlyphSettingsState.Loading)
        var count = 0
        val tap = TorchTileTap(this, settings) { count++ }
        tap.submit()
        assertEquals(0, count)
        yield()
        settings.value = ready()
        yield()
        assertEquals(1, count)
        settings.value = GlyphSettingsState.Ready(GlyphSettings(enabled = false))
        yield()
        assertEquals(1, count)
    }

    @Test fun unavailableReadDoesNotReplayAfterRecovery() = runBlocking<Unit> {
        val settings = MutableStateFlow<GlyphSettingsState>(GlyphSettingsState.Loading)
        var count = 0
        val tap = TorchTileTap(this, settings) { count++ }
        tap.submit()
        yield()
        settings.value = GlyphSettingsState.Unavailable
        yield()
        tap.submit()
        settings.value = ready()
        yield()
        assertEquals(0, count)
    }

    @Test fun startupTimeoutDoesNotReplay() = runBlocking<Unit> {
        val settings = MutableStateFlow<GlyphSettingsState>(GlyphSettingsState.Loading)
        var count = 0
        val tap = TorchTileTap(this, settings, timeoutMs = 25L) { count++ }
        tap.submit()
        yield()
        delay(100)
        settings.value = ready()
        yield()
        assertEquals(0, count)
    }

    @Test fun secondStartupTapCancelsFirst() = runBlocking<Unit> {
        val settings = MutableStateFlow<GlyphSettingsState>(GlyphSettingsState.Loading)
        var count = 0
        val tap = TorchTileTap(this, settings) { count++ }
        tap.submit()
        tap.submit()
        settings.value = ready()
        yield()
        assertEquals(0, count)
        tap.submit()
        assertEquals(1, count)
    }

    @Test fun explicitCancellationPreventsLateToggle() = runBlocking<Unit> {
        val settings = MutableStateFlow<GlyphSettingsState>(GlyphSettingsState.Loading)
        var count = 0
        val tap = TorchTileTap(this, settings) { count++ }
        tap.submit()
        tap.cancel()
        settings.value = ready()
        yield()
        assertEquals(0, count)
    }
}
