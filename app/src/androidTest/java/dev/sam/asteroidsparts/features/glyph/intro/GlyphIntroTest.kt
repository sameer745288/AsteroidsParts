package dev.sam.asteroidsparts.features.glyph.intro

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import androidx.test.platform.app.InstrumentationRegistry
import dev.sam.asteroidsparts.features.glyph.pressDuringPlayback
import dev.sam.asteroidsparts.features.glyph.waitDuringPlayback
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GlyphIntroTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var finished = 0
    private var left = 0

    private fun show() = rule.setContent {
        AsteroidsPartsTheme { GlyphIntro(onFinish = { finished++ }, onLeave = { left++ }) }
    }
    private fun next(times: Int = 1) = repeat(times) {
        rule.onNode(hasText("Continue") or hasText("Get started")).performClick(); rule.waitForIdle()
    }
    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        if (rule.mainClock.autoAdvance) rule.waitForIdle()
    }
    private val phone get() = rule.onNodeWithContentDescription("Phone illustration")
    private fun torch(on: Boolean) = phone.assert(SemanticsMatcher.expectValue(
        SemanticsProperties.StateDescription, if (on) "Glyph torch on" else "Glyph torch off"))

    @Test fun everyPageInOrderThenFinish() {
        show()
        rule.onNodeWithContentDescription("Navigate back").assertDoesNotExist()
        for (title in listOf("Meet Glyph.", "Hold to illuminate.", "Light, your way.", "There’s more below.",
            "See it before you set it.")) { rule.onNodeWithText(title).assertExists(); next() }
        rule.onNodeWithText("Let there be light.").assertExists()
        rule.onNodeWithText("Skip").assertDoesNotExist()
        rule.onNodeWithContentDescription("Open SAM’s GitHub page").performScrollTo().assertHasClickAction()
        assertEquals(0, finished)
        rule.onNodeWithText("Explore Glyph").performClick()
        assertEquals(1, finished); assertEquals(0, left)
    }

    @Test fun skipOpensCreditsAndBackGoesOnePage() {
        show(); rule.onNodeWithText("Skip").performClick()
        rule.onNodeWithText("Let there be light.").assertExists()
        assertEquals(0, finished)
        back(); rule.onNodeWithText("See it before you set it.").assertExists()
    }

    @Test fun torchNeedsALongPressAndResetsWhenThePageIsLeft() {
        show(); next(); torch(false)
        phone.performTouchInput { down(center); advanceEventTime(80); up() }; torch(false)
        phone.performTouchInput { down(center); advanceEventTime(80); cancel() }; torch(false)
        phone.performTouchInput { longClick() }; torch(true)
        phone.performTouchInput { longClick() }; torch(false)
        phone.performTouchInput { longClick() }; next(); back(); torch(false)
    }

    @Test fun controlsAreLocalAndCarriedToTheNextPage() {
        val repository = GlyphSettingsRepository.get(rule.activity)
        rule.waitUntil { repository.state.value is dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState.Ready }
        val before = repository.state.value
        show(); next(2)
        val slider = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        for (level in 1..8) {
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(level.toFloat()) }
            rule.onNodeWithText("$level/8").assertExists()
        }
        rule.onNodeWithText("Glyph lights").performClick()
        slider.assertIsNotEnabled()
        rule.onNodeWithText("Turn on Glyph lights").assertExists()
        rule.onNodeWithText("8/8").assertExists()
        next()
        rule.onNodeWithText("8/8").assertExists()
        slider.assertIsNotEnabled()
        rule.onNodeWithText("Glyph lights").performClick()
        slider.assertIsEnabled()
        assertEquals(before, repository.state.value)
    }

    @Test fun onlyTheSheetMovesAndBackClosesItFirst() {
        show(); next(2)
        val phoneAt = phone.getUnclippedBoundsInRoot()
        val lights = rule.onNodeWithText("Glyph lights").getUnclippedBoundsInRoot()
        next()
        assertEquals(phoneAt, phone.getUnclippedBoundsInRoot())
        assertEquals(lights, rule.onNodeWithText("Glyph lights").getUnclippedBoundsInRoot())
        val handle = rule.onNode(SemanticsMatcher("opens the panel") {
            it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == "Expand settings" })
        handle.performClick(); rule.waitForIdle()
        rule.onNodeWithText("Swipe up for more settings").assertDoesNotExist()
        assertEquals(phoneAt, phone.getUnclippedBoundsInRoot())
        back(); rule.onNodeWithText("There’s more below.").assertExists()
        assertEquals(lights, rule.onNodeWithText("Glyph lights").getUnclippedBoundsInRoot())
        rule.onNodeWithText("Swipe up for more settings").performTouchInput { swipeUp(endY = top - 900f) }
        rule.waitForIdle()
        rule.onNodeWithText("Follow battery saver").performClick()
        rule.onNodeWithText("Call animations and per-contact settings").performScrollTo().performClick()
        rule.onNodeWithText("See it before you set it.").assertExists()
    }

    @Test fun previewLightsMoveStopCompleteAndReplay() {
        show(); next(4)
        rule.waitUntil(5_000) { rule.onAllNodes(hasContentDescription("Play preview") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.autoAdvance = false
        val button = Rect().also { rule.waitDuringPlayback("Play preview").getBoundsInScreen(it) }
        val idle = lights(button)
        rule.pressDuringPlayback("Play preview")
        rule.waitDuringPlayback("Stop preview")
        assertTrue("The lights did not move", distinctLights(button) >= 4)
        rule.pressDuringPlayback("Stop preview")
        rule.waitDuringPlayback("Play preview")
        repeat(30) { rule.mainClock.advanceTimeByFrame() }
        SystemClock.sleep(200) // Let the display show the last drawn frame.
        assertEquals(idle, lights(button))

        rule.pressDuringPlayback("Play preview")
        rule.waitDuringPlayback("Stop preview")
        assertTrue("The lights did not move again", distinctLights(button) >= 4)
        rule.waitDuringPlayback("Play preview", 40_000)

        rule.pressDuringPlayback("Play preview")
        rule.waitDuringPlayback("Stop preview")
        back() // Leaving the page ends playback, so the screen can settle again.
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("There’s more below.").assertExists()
        next()
        rule.onNodeWithContentDescription("Stop preview").assertDoesNotExist()
    }

    private fun distinctLights(button: Rect): Int {
        val seen = mutableSetOf<Int>()
        val end = SystemClock.uptimeMillis() + 3_000
        while (SystemClock.uptimeMillis() < end) { rule.mainClock.advanceTimeByFrame(); seen += lights(button) }
        return seen.size
    }

    /** Pixels of the phone picture above and left of the play button, as really displayed. */
    private fun lights(button: Rect): Int {
        val height = button.height() * 3
        val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            .copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(button.left * height)
        screen.getPixels(pixels, 0, button.left, 0, button.top - height, button.left, height)
        return pixels.contentHashCode()
    }

    @Test fun pageAndValuesSurviveRecreation() {
        val restore = StateRestorationTester(rule)
        restore.setContent { AsteroidsPartsTheme { GlyphIntro({ finished++ }, { left++ }) } }
        next(2)
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }
        restore.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Light, your way.").assertExists()
        rule.onNodeWithText("5/8").assertExists()
    }
}
