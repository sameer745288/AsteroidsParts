package dev.sam.asteroidsparts.features.assist.tour

import android.graphics.Rect
import android.media.AudioManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sam.asteroidsparts.features.actions.apps.launchableActivities
import dev.sam.asteroidsparts.features.actions.apps.launcherAppCatalog
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsRepository
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistTourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var finished = 0
    private var left = 0

    @Composable private fun Tour() {
        val scope = rememberCoroutineScope()
        val catalog = remember { launcherAppCatalog(rule.activity, scope) }
        AsteroidsPartsTheme { AssistTour({ catalog }, onFinish = { finished++ }, onLeave = { left++ }) }
    }
    private fun show() = rule.setContent { Tour() }
    private val primary = hasText("Get started") or hasText("Choose action") or hasText("Continue") or hasText("Done")
    private fun next(times: Int = 1) = repeat(times) { rule.onNode(primary).performClick(); rule.waitForIdle() }
    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }
    private fun title(text: String) = rule.onNode(hasText(text) and SemanticsMatcher.keyIsDefined(
        SemanticsProperties.Heading)).assertExists()
    private val key get() = rule.onNodeWithContentDescription("Illustrated Assist Key")
    private fun preview(gesture: String, action: String) =
        rule.onNodeWithContentDescription("$gesture preview: $action").assertExists()
    private fun row(gesture: String) = rule.onNode(hasText(gesture) and hasClickAction())

    @Test fun everyPageInOrderThenFinish() {
        show()
        rule.onNodeWithContentDescription("Navigate back").assertDoesNotExist()
        for (page in listOf("Meet the Assist Key.", "Three ways to press.", "Single press", "Cycle sound modes.",
            "Avoid pocket presses.")) { title(page); next() }
        title("Make it yours.")
        rule.onNodeWithText("Skip").assertDoesNotExist()
        rule.onNodeWithContentDescription("Open SAM’s GitHub page").performScrollTo().assertHasClickAction()
        assertEquals(0, finished)
        rule.onNodeWithText("Explore Assist Key").performClick()
        assertEquals(1, finished); assertEquals(0, left)
    }

    @Test fun skipOpensTheSummaryAndBackGoesOnePage() {
        show(); rule.onNodeWithText("Skip").performClick()
        title("Make it yours."); assertEquals(0, finished)
        back(); title("Avoid pocket presses.")
        back(); title("Cycle sound modes.")
    }

    /** Real time: the key is timed with the system clock, like the real one. */
    @Test fun theIllustratedKeyTellsTheThreePressesApart() {
        show(); next()
        // Straight to the window. performTouchInput waits for idle, which is too slow for a double press.
        val at = Rect().also { area ->
            val node = key.fetchSemanticsNode().boundsInWindow
            area.set(node.left.toInt(), node.top.toInt(), node.right.toInt(), node.bottom.toInt())
        }
        var downAt = 0L
        fun touch(action: Int) = rule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) downAt = now
            MotionEvent.obtain(downAt, now, action, at.exactCenterX(), at.exactCenterY(), 0)
                .also { it.source = InputDevice.SOURCE_TOUCHSCREEN; rule.activity.window.decorView.dispatchTouchEvent(it) }.recycle()
        }
        fun press(hold: Long) {
            touch(MotionEvent.ACTION_DOWN); SystemClock.sleep(hold); touch(MotionEvent.ACTION_UP)
        }
        fun tap() = press(40)
        fun selected(text: String) = rule.waitUntil(3_000) {
            rule.onAllNodesWithText("$text selected").fetchSemanticsNodes().isNotEmpty()
        }
        press(650)
        selected("Long press"); row("Long press").assertIsSelected()
        SystemClock.sleep(400); rule.waitForIdle(); row("Long press").assertIsSelected()
        tap(); SystemClock.sleep(60); tap()
        selected("Double press")
        SystemClock.sleep(400); rule.waitForIdle(); row("Double press").assertIsSelected()
        tap(); selected("Single press"); row("Single press").assertIsSelected()
        // A tick wins over a tap on the key that is still being timed.
        val long = row("Long press").fetchSemanticsNode().boundsInWindow.center
        tap()
        at.set(long.x.toInt(), long.y.toInt(), long.x.toInt(), long.y.toInt()); tap()
        SystemClock.sleep(500); rule.waitForIdle(); row("Long press").assertIsSelected()
        next(); title("Long press")
        back(); title("Three ways to press."); row("Long press").assertIsSelected()
    }

    @Test fun theThirdPageIsNamedAfterTheTickedGesture() {
        show(); next()
        for (gesture in listOf("Double press", "Long press", "Single press", "Long press")) {
            row(gesture).performClick().assertIsSelected()
            next(); title(gesture); back()
        }
    }

    @Test fun functionsAndAppsChangeOnlyTheDemo() {
        val repository = AssistSettingsRepository.get(rule.activity)
        fun saved() = runBlocking { repository.state.filterIsInstance<AssistSettingsState.Ready>().first() }
        val audio = rule.activity.getSystemService(AudioManager::class.java)
        val ringer = audio.ringerMode
        val before = saved()
        show(); next(2)
        rule.onNodeWithText("Flashlight").performClick(); preview("Single press", "Flashlight")
        key.performClick(); rule.onNodeWithText("Preview: Flashlight").assertExists()

        val match = launchableActivities(rule.activity).first { it.activityInfo.packageName == "com.android.settings" }
        val label = match.activityInfo.applicationInfo.loadLabel(rule.activity.packageManager).toString()
        rule.onNodeWithText("Apps").performClick()
        preview("Single press", "Flashlight") // Changing tabs keeps the choice.
        rule.waitUntil(10_000) { rule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(10_000) { runCatching {
            rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(label) and hasClickAction()) }.isSuccess }
        rule.onNode(hasText(label) and hasClickAction()).performClick().assertIsSelected()
        preview("Single press", label)
        key.performClick(); rule.waitForIdle()
        assertTrue("An app was opened", rule.activity.hasWindowFocus())

        back(); row("Double press").performClick(); next()
        rule.onNodeWithText("Glyph Torch").performClick()
        back(); rule.onNodeWithText(label).assertExists(); rule.onNodeWithText("Glyph Torch").assertExists()
        next(2)
        key.performClick(); rule.onNodeWithContentDescription("Sound mode: Vibrate").assertExists()
        rule.onNodeWithText("Try silent mode").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Sound mode: Silent").assertExists()
        key.performClick(); rule.onNodeWithContentDescription("Sound mode: Normal").assertExists()

        next()
        rule.onNodeWithText("Press ignored").assertExists(); rule.onNodeWithText("The sensor is covered.").assertExists()
        rule.onNodeWithText("Pocket detection").performClick(); rule.onNodeWithText("Flashlight turns on").assertExists()
        rule.onNodeWithText("Pocket detection").performClick()
        rule.onNodeWithText("Sensor clear").performScrollTo().performClick()
        rule.onNodeWithText("Flashlight turns on").assertExists()
        rule.onNodeWithText("Allow when screen is off").performScrollTo().performClick()
        rule.onNodeWithText("Screen-off actions are off.").assertExists()
        assertEquals(before, saved()); assertEquals(ringer, audio.ringerMode)
    }

    @Test fun summaryEditorSavesWithDoneAndCancelsWithBack() {
        show(); rule.onNodeWithText("Skip").performClick()
        row("Long press").performScrollTo().performClick()
        title("Long press"); rule.onNodeWithText("Skip").assertDoesNotExist()
        rule.onNodeWithText("Flashlight").performClick(); next()
        title("Make it yours.")
        row("Long press").assert(hasText("Flashlight")); row("Single press").assert(hasText("No action"))
        row("Long press").performScrollTo().performClick()
        rule.onNodeWithText("Glyph Torch").performClick(); back()
        title("Make it yours."); row("Long press").assert(hasText("Flashlight"))
    }

    @Test fun rotationKeepsThePageChoiceAndPendingEdit() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent { Tour() }
        rule.onNodeWithText("Skip").performClick()
        row("Double press").performScrollTo().performClick()
        rule.onNodeWithText("Flashlight").performClick()
        restoration.emulateSavedInstanceStateRestore()
        title("Double press"); rule.onNodeWithText("Flashlight").assertIsSelected()
        back(); title("Make it yours."); row("Double press").assert(hasText("No action"))
    }

    @Test fun firstPageLeavesBackToTheSystem() {
        show()
        assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
        assertEquals(0, finished)
        next(); assertTrue(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test fun artworkIsTheSameSizeOnEveryPageAndTheKeyStaysTouchable() {
        var width by mutableStateOf(411.dp); var font by mutableFloatStateOf(1f)
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, font)) {
                Box(Modifier.requiredWidth(width)) { Tour() }
            }
        }
        val phone = "Right side of the phone, with the Assist Key magnified below the power button"
        fun size(description: String) = rule.onNodeWithContentDescription(description, substring = true)
            .getUnclippedBoundsInRoot().let { it.width.value to it.height.value }
        for ((w, f) in listOf(411.dp to 1f, 320.dp to 1f, 320.dp to 2f, 720.dp to 1f)) {
            width = w; font = f; rule.waitForIdle()
            val expected = size(phone)
            assertEquals(minOf(w.value, 480f) - 32, expected.first, 1f)
            for (page in 1..3) {
                next()
                val art = size(" preview: ")
                assertEquals("page ${page + 1} at $w", expected.first, art.first, .6f)
                assertEquals("page ${page + 1} at $w", expected.second, art.second, .6f)
                val target = key.getUnclippedBoundsInRoot()
                assertTrue("$target", target.width >= 47.9.dp && target.height >= 47.9.dp)
            }
            next(2); size(phone).let { assertEquals(expected.second, it.second, .6f) }
            repeat(5) { back() }
        }
    }
}
