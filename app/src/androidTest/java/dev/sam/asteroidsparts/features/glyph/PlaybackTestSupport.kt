package dev.sam.asteroidsparts.features.glyph

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue

/** Compose finders wait for an idle screen, which playback never gives them. With the rule's
 * autoAdvance off, these read the live accessibility tree while drawing frames by hand. */
internal fun ComposeTestRule.pressDuringPlayback(label: String) =
    assertTrue(waitDuringPlayback(label).performAction(AccessibilityNodeInfo.ACTION_CLICK))

internal fun ComposeTestRule.waitDuringPlayback(label: String, timeoutMs: Long = 5_000): AccessibilityNodeInfo {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (SystemClock.uptimeMillis() < deadline) {
        mainClock.advanceTimeByFrame()
        automation.rootInActiveWindow?.find(label)?.let { return it }
    }
    throw AssertionError("$label did not appear")
}

private fun AccessibilityNodeInfo.find(label: String): AccessibilityNodeInfo? =
    if (contentDescription?.toString() == label) this
    else (0 until childCount).firstNotNullOfOrNull { getChild(it)?.find(label) }
